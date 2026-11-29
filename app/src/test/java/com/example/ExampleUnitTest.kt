package com.example

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @get:Rule(order = 0) val testTimeout: Timeout = Timeout.seconds(30)
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }
}
