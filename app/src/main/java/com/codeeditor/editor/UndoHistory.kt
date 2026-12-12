package com.codeeditor.editor

class EditSnapshot(val text: String, val selStart: Int, val selEnd: Int)

/**
 * Snapshot based undo/redo. Rapid consecutive edits (typing) are coalesced into one step.
 * Memory is bounded by both entry count and total characters retained.
 */
class UndoHistory(
    private val maxEntries: Int = 200,
    private val maxTotalChars: Long = 4_000_000L,
    private val coalesceMillis: Long = 700L
) {
    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()
    private var totalChars = 0L
    private var lastRecordTime = 0L

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Call right before applying a text change; [previous] is the state before the change. */
    fun recordBeforeChange(previous: EditSnapshot, nowMillis: Long, forceNewStep: Boolean = false) {
        redoStack.clear()
        val coalesce = !forceNewStep && undoStack.isNotEmpty() && nowMillis - lastRecordTime < coalesceMillis
        lastRecordTime = nowMillis
        if (coalesce) return
        undoStack.addLast(previous)
        totalChars += previous.text.length
        trim()
    }

    fun undo(current: EditSnapshot): EditSnapshot? {
        val s = undoStack.removeLastOrNull() ?: return null
        totalChars -= s.text.length
        redoStack.addLast(current)
        lastRecordTime = 0L
        return s
    }

    fun redo(current: EditSnapshot): EditSnapshot? {
        val s = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        totalChars += current.text.length
        lastRecordTime = 0L
        return s
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        totalChars = 0
    }

    private fun trim() {
        while (undoStack.size > maxEntries || (totalChars > maxTotalChars && undoStack.size > 1)) {
            val removed = undoStack.removeFirst()
            totalChars -= removed.text.length
        }
    }
}
