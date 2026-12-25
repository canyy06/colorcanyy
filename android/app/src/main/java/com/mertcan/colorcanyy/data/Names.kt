package com.mertcan.colorcanyy.data

const val NAME_LENGTH = 100

/** What a mask, a preset or a group of presets can be called when this [text] is typed. Null when the engine would not take it. */
fun typedName(text: String) = text.trim().takeIf { it.codePointCount(0, it.length) in 1..NAME_LENGTH }
