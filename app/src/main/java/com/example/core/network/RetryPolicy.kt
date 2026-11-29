package com.example.core.network

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

class AiProviderException(
  override val message: String,
  val httpStatusCode: Int? = null,
  val isRetryable: Boolean = false,
  cause: Throwable? = null,
) : Exception(message, cause)

object RetryPolicy {
  private val retryableStatusCodes = setOf(408, 429, 500, 502, 503, 504)
  private val geminiKeyRegex = Regex("AIza[0-9A-Za-z_-]{20,}")
  private val groqKeyRegex = Regex("gsk_[0-9A-Za-z_-]{16,}")
  private val bearerRegex = Regex("Bearer\\s+[A-Za-z0-9._-]+", RegexOption.IGNORE_CASE)
  private val rawHttpRegex = Regex("\\(?\\bHTTP\\s*\\d{3}\\b\\)?", RegexOption.IGNORE_CASE)

  fun isRetryableStatus(code: Int): Boolean = code in retryableStatusCodes

  fun isModelUnavailableOrMismatch(error: Throwable): Boolean {
    val code =
      when (error) {
        is AiProviderException -> error.httpStatusCode
        is HttpException -> error.code()
        else -> null
      }
    if (code == 404) return true
    val msg = error.message.orEmpty().lowercase()
    if (code == 400 && (
        "model" in msg ||
          "not found" in msg ||
          "not supported" in msg ||
          "unknown" in msg ||
          "unavailable" in msg ||
          "invalid argument" in msg ||
          "incompatible" in msg
      )
    ) {
      return true
    }
    return "model not found" in msg ||
      "model_not_found" in msg ||
      "decommissioned" in msg ||
      "does not exist" in msg ||
      "isn't enabled" in msg
  }

  fun redactSecrets(raw: String): String =
    raw
      .replace(geminiKeyRegex, "AIza••••REDACTED")
      .replace(groqKeyRegex, "gsk_••••REDACTED")
      .replace(bearerRegex, "Bearer ••••REDACTED")

  fun sanitizeUserFacingMessage(raw: String?): String {
    val base = redactSecrets(raw.orEmpty()).trim()
    if (base.isBlank()) {
      return "Something interrupted the connection. Please try again in a moment."
    }
    if (base.startsWith("{") || base.contains("\"error\"") || base.contains("\"status\":")) {
      return "The AI service couldn't complete that request right now. Switching or retrying automatically."
    }
    val cleaned =
      base
        .replace(rawHttpRegex, "")
        .replace(Regex("\\(\\s*\\)"), "")
        .replace(Regex("\\s{2,}"), " ")
        .trim()
        .trimEnd(':')
        .trim()
    return cleaned.ifBlank {
      "The AI service couldn't complete that request right now. Please retry."
    }
  }

  fun mapHttpError(
    code: Int,
    rawBody: String? = null,
    retryAfterHeader: String? = null,
  ): AiProviderException {
    val detail =
      rawBody
        ?.let(::redactSecrets)
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(220)
        ?.takeIf { it.isNotBlank() }
    val retryHint =
      retryAfterHeader?.trim()?.takeIf { it.isNotBlank() }?.let { " Try again in ${it}s." } ?: ""
    val msg =
      when (code) {
        400 ->
          if (detail?.contains("model", ignoreCase = true) == true) {
            "This model isn't compatible with the current request. Switching to another verified model automatically."
          } else {
            "The AI provider couldn't read this request format. Adjusting and retrying automatically."
          }
        401, 403 ->
          "Your API key wasn't accepted by this provider. Please double-check or paste a fresh key in Settings."
        404 ->
          "That model isn't active on this key right now. Automatically switching to an available model."
        408 ->
          "The AI service took too long to respond. Retrying automatically in a moment."
        429 -> {
          val isQuota = detail?.contains("quota", ignoreCase = true) == true ||
            detail?.contains("billing", ignoreCase = true) == true ||
            detail?.contains("exceeded", ignoreCase = true) == true
          if (isQuota) {
            "Provider quota is temporarily full.$retryHint Switching to an available backup engine."
          } else {
            "Provider is busy due to high request speed.$retryHint Trying backup engine automatically."
          }
        }
        in 500..599 ->
          "AI provider is temporarily busy right now. Switching to backup or retry shortly."
        else ->
          "The AI connection hit a temporary hiccup. Please try again in a moment."
      }
    return AiProviderException(
      message = msg,
      httpStatusCode = code,
      isRetryable = isRetryableStatus(code),
    )
  }

  fun mapThrowable(error: Throwable): AiProviderException {
    if (error is AiProviderException) {
      return AiProviderException(
        message = sanitizeUserFacingMessage(error.message),
        httpStatusCode = error.httpStatusCode,
        isRetryable = error.isRetryable,
        cause = error.cause,
      )
    }
    if (error is HttpException) {
      val errBody = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
      val retryAfter = runCatching { error.response()?.headers()?.get("Retry-After") }.getOrNull()
      return mapHttpError(error.code(), errBody, retryAfter)
    }
    return when (error) {
      is SocketTimeoutException ->
        AiProviderException(
          message = "The response timed out while waiting for the provider. Check your network and retry.",
          httpStatusCode = 408,
          isRetryable = true,
          cause = error,
        )
      is UnknownHostException, is ConnectException ->
        AiProviderException(
          message = "Unable to reach the AI service (offline or DNS issue). Please check your internet connection.",
          isRetryable = true,
          cause = error,
        )
      is SerializationException ->
        AiProviderException(
          message = "Received an incomplete reply from the provider. Please try sending again.",
          isRetryable = true,
          cause = error,
        )
      is IOException ->
        AiProviderException(
          message = "Network connection was interrupted. Please check your internet and retry.",
          isRetryable = true,
          cause = error,
        )
      else ->
        AiProviderException(
          message = sanitizeUserFacingMessage(error.localizedMessage),
          isRetryable = false,
          cause = error,
        )
    }
  }

  suspend fun <T> withExponentialBackoff(
    maxAttempts: Int = 3,
    initialDelayMs: Long = 700L,
    maxDelayMs: Long = 5_000L,
    block: suspend (attempt: Int) -> T,
  ): T {
    var currentDelay = initialDelayMs
    var lastError: Throwable? = null

    for (attempt in 1..maxAttempts) {
      try {
        return block(attempt)
      } catch (e: CancellationException) {
        throw e
      } catch (e: AiProviderException) {
        lastError = e
        if (!e.isRetryable || attempt == maxAttempts) throw e
      } catch (e: IOException) {
        lastError = mapThrowable(e)
        if (attempt == maxAttempts) throw lastError
      }

      val jitter = Random.nextLong(100L, 320L)
      delay((currentDelay + jitter).coerceAtMost(maxDelayMs))
      currentDelay = (currentDelay * 2).coerceAtMost(maxDelayMs)
    }

    throw (lastError ?: AiProviderException("Connection was interrupted. Please try again."))
  }
}
