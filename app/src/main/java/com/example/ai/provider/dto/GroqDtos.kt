package com.example.ai.provider.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class GroqChatRequest(
  val model: String,
  val messages: List<GroqMessage>,
  val stream: Boolean = true,
  val temperature: Double = 0.7,
  @SerialName("stream_options") val streamOptions: GroqStreamOptions? = GroqStreamOptions(),
)

@Serializable
data class GroqStreamOptions(
  @SerialName("include_usage") val includeUsage: Boolean = true,
)

@Serializable
data class GroqMessage(
  val role: String,
  val content: JsonElement,
) {
  companion object {
    fun text(role: String, text: String): GroqMessage =
      GroqMessage(role = role, content = JsonPrimitive(text))

    fun multimodal(
      role: String,
      text: String,
      imageDataUris: List<String>,
    ): GroqMessage {
      if (imageDataUris.isEmpty()) return text(role, text)
      val parts: JsonArray = buildJsonArray {
        add(
          buildJsonObject {
            put("type", "text")
            put("text", text.ifBlank { "Analyze the attached image(s) accurately." })
          }
        )
        imageDataUris.forEach { dataUri ->
          add(
            buildJsonObject {
              put("type", "image_url")
              put(
                "image_url",
                buildJsonObject {
                  put("url", dataUri)
                },
              )
            }
          )
        }
      }
      return GroqMessage(role = role, content = parts)
    }
  }
}

@Serializable
data class GroqStreamChunk(
  val choices: List<GroqChoice> = emptyList(),
  val usage: GroqUsage? = null,
)

@Serializable
data class GroqChoice(
  val delta: GroqDelta? = null,
  @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
data class GroqDelta(
  val content: String? = null,
)

@Serializable
data class GroqUsage(
  @SerialName("prompt_tokens") val promptTokens: Int = 0,
  @SerialName("completion_tokens") val completionTokens: Int = 0,
  @SerialName("total_tokens") val totalTokens: Int = 0,
)

@Serializable
data class GroqTranscriptionResponse(
  val text: String = "",
  val language: String? = null,
  val duration: Double? = null,
  val segments: List<GroqTranscriptionSegment> = emptyList(),
)

@Serializable
data class GroqTranscriptionSegment(
  val id: Int = 0,
  val start: Double = 0.0,
  val end: Double = 0.0,
  val text: String = "",
)

@Serializable
data class GroqModelsListResponse(
  val data: List<GroqModelInfoDto> = emptyList(),
)

@Serializable
data class GroqModelInfoDto(
  val id: String = "",
  @SerialName("owned_by") val ownedBy: String = "",
  val active: Boolean = true,
)

