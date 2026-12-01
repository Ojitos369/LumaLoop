package com.ojitos369.lumaloop.preferences;

public class TagImportSummary {
    public final int applied;
    public final int ambiguous;
    public final int notFound;
    public TagImportSummary(int applied, int ambiguous, int notFound) {
        this.applied = applied; this.ambiguous = ambiguous; this.notFound = notFound;
    }
}
