package com.antigravity.ime.normal.core

/**
 * Zero-allocation primitive ring buffer tracking UTF-16 lengths of committed texts
 * so the toolbar Undo button can remove the last tap atomically.
 */
class UndoTracker(private val capacity: Int = 64) {
    private val lengths = IntArray(capacity)
    private var head = 0
    private var size = 0

    fun recordCommit(text: String) {
        if (text.isEmpty()) return
        val writeIdx = (head + size) % capacity
        lengths[writeIdx] = text.length
        if (size < capacity) {
            size++
        } else {
            head = (head + 1) % capacity
        }
    }

    fun popLastLength(): Int? {
        if (size == 0) return null
        size--
        val idx = (head + size) % capacity
        return lengths[idx]
    }

    fun clear() {
        head = 0
        size = 0
    }

    fun canUndo(): Boolean = size > 0
}
