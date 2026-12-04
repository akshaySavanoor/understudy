package dev.understudy.speech;

import java.util.Locale;

/**
 * What a learned chat line or voice clip was <i>for</i>, judged only from what was happening when it was said
 * (never from the words, so it works in any language or slang).
 */
public enum LineRole {
    /** Said shortly after the speaker joined. */
    GREETING,
    /** Said right after someone else spoke. */
    ANSWER,
    /** Said while hurt, near a hostile mob, or on low health. */
    DANGER,
    /** Proved to make a friend walk over (see {@code CallLearner}). */
    CALL,
    /** Anything else. */
    GENERAL;

    public static LineRole parse(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return GENERAL;
        }
    }
}
