package com.nova.lifeos.voice;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Persian-aware semantic turn detector (4-state machine: SPEAKING -> POSSIBLE_END -> RESUME -> COMMIT).
 * Prevents mid-sentence cutoffs on connectors/prepositions while committing crisp terminal commands quickly.
 */
public final class PersianEndpointEngine {

    public enum TurnState {
        SPEAKING, POSSIBLE_END, RESUME, COMMIT
    }

    public enum TrailingClass {
        CONTINUATION(2200L),
        COMPLETION(1100L),
        AMBIGUOUS(1600L);

        public final long graceMs;

        TrailingClass(long graceMs) {
            this.graceMs = graceMs;
        }
    }

    private static final Set<String> CONTINUATION_TOKENS = new HashSet<>(Arrays.asList(
        "به", "رو", "را", "و", "که", "از", "با", "برای", "میخوام", "می خوام",
        "درباره", "راجع به", "توی", "روی", "بگو", "ببین", "یه", "اینکه"
    ));

    private static final Set<String> COMPLETION_TOKENS = new HashSet<>(Arrays.asList(
        "کن", "بزن", "بده", "بذار", "باز کن", "خاموش کن", "روشن کن",
        "چنده", "چیه", "کی بود", "بفرست", "پخش کن", "ذخیره کن", "پاک کن"
    ));

    private static final long MAX_SILENCE_CAP_MS = 3000L;

    private TurnState state = TurnState.SPEAKING;
    private String lastNormalizedPartial = "";
    private long lastActivityMs = 0L;
    private long possibleEndStartMs = 0L;

    public synchronized void reset(long nowMs) {
        state = TurnState.SPEAKING;
        lastNormalizedPartial = "";
        lastActivityMs = nowMs;
        possibleEndStartMs = 0L;
    }

    public synchronized void onSpeechEnergy(long nowMs) {
        lastActivityMs = nowMs;
        if (state == TurnState.POSSIBLE_END) {
            state = TurnState.RESUME;
            possibleEndStartMs = 0L;
        }
    }

    public synchronized void onPartialText(String rawPartial, long nowMs) {
        String norm = normalizePersian(rawPartial);
        if (!norm.isEmpty() && !norm.equals(lastNormalizedPartial)) {
            lastNormalizedPartial = norm;
            lastActivityMs = nowMs;
            if (state == TurnState.POSSIBLE_END) {
                state = TurnState.RESUME;
                possibleEndStartMs = 0L;
            }
        }
    }

    public synchronized boolean shouldCommit(long nowMs) {
        if (state == TurnState.COMMIT) return true;
        if (lastNormalizedPartial.isEmpty()) return false;

        long silenceMs = nowMs - lastActivityMs;
        if (silenceMs >= MAX_SILENCE_CAP_MS) {
            state = TurnState.COMMIT;
            return true;
        }

        TrailingClass tc = classifyTrailing(lastNormalizedPartial);
        if (silenceMs >= tc.graceMs) {
            state = TurnState.COMMIT;
            return true;
        }

        if (silenceMs >= 400L && state != TurnState.POSSIBLE_END) {
            state = TurnState.POSSIBLE_END;
            possibleEndStartMs = nowMs;
        }
        return false;
    }

    public synchronized String getLastPartial() {
        return lastNormalizedPartial;
    }

    public synchronized TurnState getState() {
        return state;
    }

    public static TrailingClass classifyTrailing(String normalized) {
        if (normalized == null || normalized.isEmpty()) return TrailingClass.AMBIGUOUS;
        String[] parts = normalized.split("\\s+");
        if (parts.length == 0) return TrailingClass.AMBIGUOUS;

        String last1 = parts[parts.length - 1];
        String last2 = parts.length >= 2 ? parts[parts.length - 2] + " " + last1 : last1;

        if (COMPLETION_TOKENS.contains(last2) || COMPLETION_TOKENS.contains(last1)) {
            return TrailingClass.COMPLETION;
        }
        if (CONTINUATION_TOKENS.contains(last2) || CONTINUATION_TOKENS.contains(last1)) {
            return TrailingClass.CONTINUATION;
        }
        return TrailingClass.AMBIGUOUS;
    }

    public static String normalizePersian(String raw) {
        if (raw == null) return "";
        return raw
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('\u200c', ' ')
            .replaceAll("\\s+", " ")
            .trim();
    }
}
