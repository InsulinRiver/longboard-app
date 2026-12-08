package io.insulinriver.cairn.test.ui.m4

import io.insulinriver.cairn.test.shadow.CatalogKey1
import io.insulinriver.cairn.test.shadow.Key1Answer
import io.insulinriver.cairn.test.shadow.Key1Status
import io.insulinriver.cairn.test.shadow.MatchCandidate
import io.insulinriver.cairn.test.shadow.NormalizedLine
import io.insulinriver.cairn.test.shadow.key1CassetteKey
import io.insulinriver.cairn.test.shadow.parseKey1Output
import io.insulinriver.cairn.test.shadow.promptIds

/** Model absent or blocked. */
class UnavailableModel : CatalogKey1 {
    var calls: Int = 0
    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer {
        calls += 1
        return Key1Answer(Key1Status.UNAVAILABLE, null)
    }
}

/** Model answered none. */
class NoneModel : CatalogKey1 {
    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer =
        Key1Answer(Key1Status.NONE, null)
}

/**
 * Replays a recorded answer. A missing key is unavailable, not a guess.
 * Cassette text is an id that was shown, or the word none.
 */
class CassetteModel(private val script: Map<String, String>) : CatalogKey1 {
    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer {
        val key = key1CassetteKey(line.words, candidates.map { it.id })
        val raw = script[key] ?: return Key1Answer(Key1Status.UNAVAILABLE, null)
        val shown = candidates.map { it.id }.toSet()
        val prompt = promptIds(candidates).associate { (promptId, candidate) -> promptId to candidate.id }
        val (status, token) = parseKey1Output(raw, shown + prompt.keys)
        val itemId = when {
            status != Key1Status.CANDIDATE -> null
            token in shown -> token
            else -> prompt[token]
        }
        val parsed = if (status == Key1Status.CANDIDATE && itemId == null) Key1Status.INVALID else status
        return Key1Answer(parsed, itemId)
    }
}

/** Always a different id, an id that was not shown, or malformed text. */
class AdversarialModel : CatalogKey1 {
    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer {
        if (candidates.size >= 2) return Key1Answer(Key1Status.CANDIDATE, candidates[1].id)
        return Key1Answer(Key1Status.CANDIDATE, "not-shown")
    }
}

/**
 * Returns Key 2's top candidate. Ceiling use only: this is not a measurement of a model.
 */
class EchoKey2Model : CatalogKey1 {
    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer {
        val top = candidates.firstOrNull() ?: return Key1Answer(Key1Status.NONE, null)
        return Key1Answer(Key1Status.CANDIDATE, top.id)
    }
}
