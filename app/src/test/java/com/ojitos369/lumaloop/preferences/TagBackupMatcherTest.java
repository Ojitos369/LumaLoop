package com.ojitos369.lumaloop.preferences;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TagBackupMatcherTest {
    private final List<TagBackupMatcher.Candidate> files = Arrays.asList(
            new TagBackupMatcher.Candidate("content://a/1", "same.jpg", 10L),
            new TagBackupMatcher.Candidate("content://a/2", "same.jpg", 20L),
            new TagBackupMatcher.Candidate("content://a/3", "unique.jpg", 30L));

    @Test public void exactUriWins() {
        assertEquals("content://a/2", TagBackupMatcher.match("content://a/2", "same.jpg", 10L, files).uri);
    }
    @Test public void uniqueNameMatches() {
        assertEquals("content://a/3", TagBackupMatcher.match("content://old/3", "unique.jpg", null, files).uri);
    }
    @Test public void duplicateNameIsAmbiguous() {
        TagBackupMatcher.Match result = TagBackupMatcher.match(null, "same.jpg", null, files);
        assertNull(result.uri);
        assertTrue(result.ambiguous);
    }
    @Test public void oldBackupUsesOnlyUniqueName() {
        assertEquals("content://a/3", TagBackupMatcher.match(null, "unique.jpg", null, files).uri);
        assertTrue(TagBackupMatcher.match(null, "same.jpg", null, files).ambiguous);
    }
    @Test public void sizeDisambiguatesFallback() {
        assertEquals("content://a/2", TagBackupMatcher.match(null, "same.jpg", 20L, files).uri);
    }
    @Test public void legacyUriKeyMatchesExactUri() {
        assertEquals("content://a/1", TagBackupMatcher.matchLegacyKey("content://a/1", files).uri);
    }
    @Test public void legacyUriKeyFallsBackToEncodedUniqueName() {
        assertEquals("content://a/3",
                TagBackupMatcher.matchLegacyKey("content://old/tree/primary%3APictures%2Funique.jpg", files).uri);
        assertTrue(TagBackupMatcher.matchLegacyKey("content://old/x/same.jpg", files).ambiguous);
    }
}
