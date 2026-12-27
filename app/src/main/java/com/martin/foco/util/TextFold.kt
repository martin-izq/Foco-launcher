package com.martin.foco.util

import java.text.Normalizer

private val marks = Regex("\\p{Mn}+")

/** Lowercase and without accents, to search and sort names: "camara" finds "Cámara", and Á sorts as A. */
fun String.folded(): String = Normalizer.normalize(this, Normalizer.Form.NFD).replace(marks, "").lowercase()
