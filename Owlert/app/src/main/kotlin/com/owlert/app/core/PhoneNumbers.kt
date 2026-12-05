package com.owlert.app.core

object PhoneNumbers {
  private const val SIGNIFICANT_DIGITS = 10

  /**
   * Turns a phone number into a comparison key, so "+91 98765-43210", "098765 43210" and
   * "9876543210" all match. Calls and SMS often report the same sender in different formats.
   * Keeps the last 10 digits; returns "" for hidden/unknown numbers.
   */
  fun key(raw: String?): String {
    val digits = raw.orEmpty().filter { it.isDigit() }
    return if (digits.length > SIGNIFICANT_DIGITS) digits.takeLast(SIGNIFICANT_DIGITS) else digits
  }
}
