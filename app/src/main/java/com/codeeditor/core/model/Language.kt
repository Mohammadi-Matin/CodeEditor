package com.codeeditor.core.model

enum class Language(val displayName: String, val extensions: Set<String>) {
    C("C", setOf("c")),
    CPP("C++", setOf("cpp", "cc", "cxx", "h", "hpp", "hh", "hxx")),
    PYTHON("Python", setOf("py", "pyw")),
    NOTEBOOK("Jupyter (JSON)", setOf("ipynb")),
    PLAIN("Plain text", emptySet());

    companion object {
        fun fromFileName(name: String): Language {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty()) return PLAIN
            return values().firstOrNull { ext in it.extensions } ?: PLAIN
        }
    }
}
