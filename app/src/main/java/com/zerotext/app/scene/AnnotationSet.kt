package com.zerotext.app.scene

/**
 * Coexistence rules for the annotation language.
 *
 *  - Four marks live at once, at most one of them a patch.
 *  - A fifth thing matters: the oldest quiet mark leaves to make room. A patch never leaves to
 *    make room for a quieter mark; it is replaced only by a new patch.
 *  - Marks enter one at a time, loudest first: patch, pointer, rule, bracket, connector.
 *  - Marks leave in the reverse of the order they arrived, so the patch is always the last thing
 *    to go.
 *
 * Pure Kotlin so all of it can be tested off device.
 */
class AnnotationSet(
    private val maxLive: Int = 4,
    private val enterIntervalMs: Long = 180L,
    private val exitIntervalMs: Long = 140L
) {

    private val live = LinkedHashMap<String, Annotation>()
    private val entering = ArrayDeque<Annotation>()
    private val leaving = ArrayDeque<String>()
    private var nextEnterAtMs = 0L
    private var nextExitAtMs = 0L

    /** Queue a new set of marks. Anything already live that is not in the new set will leave. */
    fun submit(incomingAll: List<Annotation>, nowMs: Long) {
        // One patch per screen, ever: if a caller offers two, the first wins.
        val seenPatch = incomingAll.firstOrNull { it.kind == MarkKind.PATCH }
        val incoming = incomingAll.filter { it.kind != MarkKind.PATCH || it === seenPatch }
        val wanted = incoming.associateBy { it.id }

        // A new patch replaces the old one; the old patch leaves last.
        val incomingPatch = incoming.firstOrNull { it.kind == MarkKind.PATCH }
        if (incomingPatch != null) {
            live.entries.firstOrNull { it.value.kind == MarkKind.PATCH && it.key != incomingPatch.id }
                ?.let { queueExit(it.key) }
        }

        for (annotation in incoming.sortedByDescending { it.kind.rank }) {
            if (live.containsKey(annotation.id) || entering.any { it.id == annotation.id }) continue
            entering.addLast(annotation)
        }

        // Marks that are no longer wanted leave, quietly first, oldest first.
        val stale = live.values
            .filter { !wanted.containsKey(it.id) }
            .sortedWith(compareByDescending<Annotation> { it.kind.quiet }.thenBy { it.createdAtMs })
        for (annotation in stale) queueExit(annotation.id)

        evictOverflow()
        if (nextEnterAtMs == 0L) nextEnterAtMs = nowMs
        if (nextExitAtMs == 0L) nextExitAtMs = nowMs
    }

    /** Advance the enter and leave queues. Call this on a short tick. */
    fun tick(nowMs: Long): List<Annotation> {
        while (leaving.isNotEmpty() && nowMs >= nextExitAtMs) {
            val id = leaving.removeFirst()
            live.remove(id)
            nextExitAtMs = nowMs + exitIntervalMs
        }
        while (entering.isNotEmpty() && nowMs >= nextEnterAtMs) {
            if (live.size >= maxLive) break
            val annotation = entering.removeFirst()
            if (annotation.kind == MarkKind.PATCH) {
                live.values.firstOrNull { it.kind == MarkKind.PATCH && it.id != annotation.id }
                    ?.let { queueExit(it.id) }
            }
            live[annotation.id] = annotation
            nextEnterAtMs = nowMs + enterIntervalMs
        }
        return live.values.toList()
    }

    fun live(): List<Annotation> = live.values.toList()

    fun liveCount(): Int = live.size

    fun pendingCount(): Int = entering.size

    fun clear() {
        live.clear()
        entering.clear()
        leaving.clear()
        nextEnterAtMs = 0L
        nextExitAtMs = 0L
    }

    private fun queueExit(id: String) {
        if (live.containsKey(id) && !leaving.contains(id)) leaving.addLast(id)
        entering.removeAll { it.id == id }
    }

    private fun evictOverflow() {
        while (live.size + entering.size > maxLive) {
            val victim = live.values
                .filter { it.kind.quiet }
                .minByOrNull { it.kind.rank * 1_000_000L + it.createdAtMs }
            if (victim == null) {
                // Everything live is loud: drop the oldest queued quiet mark instead.
                val queued = entering.filter { it.kind.quiet }.minByOrNull { it.kind.rank }
                if (queued != null) entering.remove(queued) else break
            } else {
                queueExit(victim.id)
            }
        }
    }
}
