package com.rakshachetna.app.ai.detection

import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.SignalSource
import java.text.Normalizer
import java.time.Instant
import java.util.Locale

internal class EmergencyTextClassifier {
    fun classify(input: String, at: Instant): DetectionResult {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        if (words(normalized).isBlank()) return result(at, DetectionAvailability.Waiting, "Enter a phrase to test.")
        val sentences = normalized.split(Regex("""[.!?\n।॥]+"""))
        var contextSuppressed = false
        val clauses = sentences.flatMap { sentence ->
            if (matchesAny(words(sentence), examplePhrases)) {
                contextSuppressed = true
                emptyList()
            } else splitIntoClauses(sentence).map(::words)
        }
        for (clause in clauses) {
            val distressed = matchesAny(clause, distressPhrases)
            val direct = matchesAny(clause, requestPhrases) || clause == "help"
            if (!distressed && !direct) continue
            if (!distressed && matchesAny(clause, ordinaryPhrases)) {
                contextSuppressed = true
                continue
            }
            if (distressed || !matchesAny(clause, negationPhrases)) {
                return result(
                    at, DetectionAvailability.Available,
                    if (distressed) "A supported distress phrase matched."
                    else "A supported request for urgent help matched.",
                    detected = true
                )
            }
            contextSuppressed = true
        }
        return result(
            at, DetectionAvailability.Available,
            if (contextSuppressed) "A phrase was suppressed by negation or ordinary context."
            else "No supported emergency phrase matched.",
            detected = false
        )
    }

    /** Count only clean, explicit help requests within a single finalized utterance. */
    fun repeatsRequest(input: String): Boolean {
        val phrase = words(Normalizer.normalize(input, Normalizer.Form.NFC).lowercase(Locale.ROOT))
        return cleanRepeat.matches(phrase)
    }

    private fun result(
        at: Instant, availability: DetectionAvailability, explanation: String, detected: Boolean? = null
    ) = DetectionResult(
        DetectionType.EmergencyText, SignalSource.ManualText, DetectionMethod.Heuristic,
        availability, at, explanation,
        outcome = detected?.let { if (it) DetectionOutcome.Detected else DetectionOutcome.NotDetected },
        score = detected?.let { if (it) 1.0 else 0.0 }
    )

    private fun splitIntoClauses(input: String): List<String> = input.split(
        Regex("""[;,]+|(?<![\p{L}\p{M}])(?:but|however|लेकिन|मगर|परंतु|पण|मात्र)(?![\p{L}\p{M}])""")
    )

    private fun matchesAny(input: String, phrases: Set<String>): Boolean =
        phrases.any { " $input ".contains(" $it ") }

    private companion object {
        val tokens = Regex("""[\p{L}\p{M}\p{N}]+""")
        fun words(text: String) = tokens.findAll(text).joinToString(" ") { it.value }
        fun phrases(vararg values: String) = values.map(::words).toSet()

        private val directRepeat = "(?:save me|help me|please help|somebody help|someone help)"
        val cleanRepeat = Regex("$directRepeat(?: $directRepeat)+")

        val requestPhrases = phrases(
            "help me", "save me", "somebody help", "someone help", "i am in danger", "i m in danger",
            "मदद कीजिए", "बचाइए मुझे", "बचाओ मुझे", "मला वाचवा लवकर", "मदत हवी आहे", "मदत करा", "i need help", "please help", "call the police", "call police",
            "call an ambulance", "send an ambulance", "call emergency services", "send help",
            "मेरी मदद करो", "कृपया मदद करें", "मुझे मदद चाहिए", "मुझे बचाओ", "पुलिस को बुलाओ",
            "पुलिस बुलाओ", "एम्बुलेंस बुलाओ",
            "मला मदत करा", "कृपया मदत करा", "मला मदत हवी", "मला वाचवा", "पोलिसांना बोलवा",
            "पोलीस बोलवा", "रुग्णवाहिका बोलवा"
        )

        val distressPhrases = phrases(
            "i can't breathe", "i can’t breathe", "i cannot breathe", "i can not breathe",
            "i am not safe", "i'm not safe", "i’m not safe", "someone is attacking me", "i am being attacked",
            "i am in immediate danger", "someone is following me", "i am being followed",
            "सांस नहीं आ रही", "साँस नहीं आ रही", "मैं सुरक्षित नहीं हूँ", "मैं सुरक्षित नहीं हूं",
            "मुझ पर हमला हो रहा है", "कोई मेरा पीछा कर रहा है",
            "श्वास घेता येत नाही", "मी सुरक्षित नाही", "माझ्यावर हल्ला होत आहे",
            "कोणी माझा पाठलाग करत आहे"
        )

        val negationPhrases = phrases(
            "no need", "not", "don't", "don’t", "never", "do not", "isn't", "isn’t",
            "need no help", "nothing is wrong", "नहीं", "मत", "ज़रूरत नहीं", "जरूरत नहीं", "नही",
            "नको", "नाही", "बोलवू नका", "मदत नको"
        )

        val ordinaryPhrases = phrases(
            "save me a seat", "save me some", "save me time", "save me money", "help me up with",
            "help me with", "when i say", "say help me", "say save me", "with my homework", "with homework", "with the homework", "with my assignment",
            "with my project", "with this recipe", "with cooking", "with my phone",
            "गृहकार्य", "होमवर्क", "प्रोजेक्ट", "अभ्यास", "गणित", "स्वयंपाक"
        )

        val examplePhrases = phrases(
            "on television", "on tv", "in the movie", "in a movie", "movie quote", "in the story", "for a drill",
            "example phrase", "for practice", "how to say", "what does", "lyrics",
            "she said", "he said", "they said", "movie scene", "song goes", "i am reading",
            "फिल्म में", "कहानी में", "उदाहरण", "सरावासाठी", "चित्रपटात", "उदाहरणार्थ"
        )
    }
}
