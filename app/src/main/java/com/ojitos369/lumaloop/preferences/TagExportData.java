package com.ojitos369.lumaloop.preferences;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class TagExportData {
    public Set<String> catalog;
    public Map<String, List<String>> mappings; // Uri.toString() -> List<String>
    public List<Entry> entries;
    public Set<String> activeTags;
    public Set<String> hiddenTags;
    public Set<String> ignoredFilterTags;
    public String tagFilterMode;
    public Boolean autoTagEnabled;

    public static class Entry {
        public String uri;
        public String name;
        public Long size;
        public List<String> tags;
    }
}
