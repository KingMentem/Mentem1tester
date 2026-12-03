package com.example.util

/**
 * Wraps an LTR token (room code, PIN, IP:port, numeric sequence) in Unicode
 * Left-to-Right Isolate (LRI = U+2066) ... Pop Directional Isolate (PDI = U+2069)
 * so Arabic RTL sentences never reorder digits or colons/dots.
 */
fun ltr(text: String): String = "\u2066$text\u2069"
