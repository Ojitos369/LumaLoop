package com.ojitos369.lumaloop.preferences;

import java.util.ArrayList;
import java.util.List;

/** Pure matching rules shared by tag backup import and unit tests. */
public final class TagBackupMatcher {
    private TagBackupMatcher() {}

    public static final class Candidate {
        public final String uri;
        public final String name;
        public final Long size;
        public Candidate(String uri, String name, Long size) {
            this.uri = uri; this.name = name; this.size = size;
        }
    }

    public static final class Match {
        public final String uri;
        public final boolean ambiguous;
        private Match(String uri, boolean ambiguous) { this.uri = uri; this.ambiguous = ambiguous; }
    }

    public static Match match(String uri, String name, Long size, List<Candidate> candidates) {
        if (uri != null) {
            for (Candidate candidate : candidates) if (uri.equals(candidate.uri)) return new Match(candidate.uri, false);
        }
        List<Candidate> matches = new ArrayList<>();
        if (name != null) for (Candidate candidate : candidates) {
            if (name.equals(candidate.name) && (size == null || size.equals(candidate.size))) matches.add(candidate);
        }
        if (matches.size() == 1) return new Match(matches.get(0).uri, false);
        return new Match(null, matches.size() > 1);
    }
}
