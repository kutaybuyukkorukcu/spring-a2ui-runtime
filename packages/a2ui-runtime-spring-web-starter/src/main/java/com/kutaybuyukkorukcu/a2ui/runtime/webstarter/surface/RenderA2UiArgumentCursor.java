package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Incremental reader for {@code renderA2Ui} tool JSON. Detects each newly closed object in the
 * top-level {@code components} array. Nested {@code components} keys inside a component object are ignored.
 */
public final class RenderA2UiArgumentCursor {

    private static final String COMPONENTS_KEY = "\"components\"";

    private final ObjectMapper objectMapper;
    private final StringBuilder buffer = new StringBuilder();
    private final Set<String> returnedObjectFingerprints = new LinkedHashSet<>();
    private int componentsArrayStart = -1;
    private int scanCursor;

    public RenderA2UiArgumentCursor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Appends an argument fragment and returns each newly closed top-level component object.
     */
    public List<Map<String, Object>> appendFragment(String fragment) {
        if (fragment == null || fragment.isEmpty()) {
            return List.of();
        }
        buffer.append(fragment);
        return drainNewlyClosedObjects();
    }

    /**
     * Replaces the buffer with a full arguments document and returns top-level component objects
     * that were not already returned from earlier fragments.
     */
    public List<Map<String, Object>> replaceWithComplete(String completeArguments) {
        if (completeArguments == null || completeArguments.isBlank()) {
            buffer.setLength(0);
            componentsArrayStart = -1;
            scanCursor = 0;
            return List.of();
        }
        buffer.setLength(0);
        buffer.append(completeArguments);
        componentsArrayStart = -1;
        scanCursor = 0;
        List<Map<String, Object>> fromScan = drainNewlyClosedObjects();
        List<Map<String, Object>> remaining = new ArrayList<>();
        for (Map<String, Object> component : parseAllTopLevelComponents(completeArguments)) {
            String fingerprint = objectFingerprint(component);
            if (!returnedObjectFingerprints.contains(fingerprint)) {
                returnedObjectFingerprints.add(fingerprint);
                remaining.add(component);
            }
        }
        List<Map<String, Object>> merged = new ArrayList<>(fromScan.size() + remaining.size());
        merged.addAll(fromScan);
        for (Map<String, Object> component : remaining) {
            if (fromScan.stream().noneMatch(existing -> objectFingerprint(existing).equals(objectFingerprint(component)))) {
                merged.add(component);
            }
        }
        return merged;
    }

    public String text() {
        return buffer.toString();
    }

    private List<Map<String, Object>> drainNewlyClosedObjects() {
        if (componentsArrayStart < 0) {
            componentsArrayStart = locateTopLevelComponentsArrayStart(buffer.toString());
            if (componentsArrayStart < 0) {
                return List.of();
            }
            scanCursor = componentsArrayStart;
        }
        List<Map<String, Object>> parsed = new ArrayList<>();
        while (true) {
            ClosedSlice slice = nextClosedObject(buffer.toString(), scanCursor);
            if (slice == null) {
                break;
            }
            scanCursor = slice.endExclusive();
            Map<String, Object> object = parseObject(slice.json());
            if (object == null) {
                continue;
            }
            String fingerprint = objectFingerprint(object);
            if (returnedObjectFingerprints.add(fingerprint)) {
                parsed.add(object);
            }
        }
        return parsed;
    }

    private List<Map<String, Object>> parseAllTopLevelComponents(String json) {
        int start = locateTopLevelComponentsArrayStart(json);
        if (start < 0) {
            return List.of();
        }
        List<Map<String, Object>> components = new ArrayList<>();
        int cursor = start;
        while (true) {
            ClosedSlice slice = nextClosedObject(json, cursor);
            if (slice == null) {
                break;
            }
            cursor = slice.endExclusive();
            Map<String, Object> object = parseObject(slice.json());
            if (object != null) {
                components.add(object);
            }
        }
        return components;
    }

    private Map<String, Object> parseObject(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            return null;
        }
    }

    private static String objectFingerprint(Map<String, Object> object) {
        Object id = object.get("id");
        return id == null ? object.toString() : String.valueOf(id);
    }

    /**
     * Locates the index just after the opening {@code [} of the root {@code components} array.
     */
    static int locateTopLevelComponentsArrayStart(String json) {
        if (json == null || json.isEmpty()) {
            return -1;
        }
        int depth = 0;
        boolean inString = false;
        boolean escape = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                if (depth == 1 && matchesKey(json, i, COMPONENTS_KEY)) {
                    int bracket = indexOfArrayOpen(json, i + COMPONENTS_KEY.length());
                    if (bracket > 0) {
                        return bracket + 1;
                    }
                }
                inString = true;
                continue;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            }
        }
        return -1;
    }

    private static boolean matchesKey(String json, int quoteIndex, String keyWithQuotes) {
        if (quoteIndex < 0 || quoteIndex + keyWithQuotes.length() > json.length()) {
            return false;
        }
        return json.regionMatches(quoteIndex, keyWithQuotes, 0, keyWithQuotes.length());
    }

    private static int indexOfArrayOpen(String json, int from) {
        boolean inString = false;
        boolean escape = false;
        for (int i = from; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
                continue;
            }
            if (c == '[') {
                return i;
            }
            if (c == '}' || c == ']') {
                return -1;
            }
        }
        return -1;
    }

    /**
     * Finds the next complete {@code {...}} object at the current array scan position, or {@code null}
     * if the object is not closed yet. Advances past commas and whitespace between elements.
     */
    static ClosedSlice nextClosedObject(String json, int arrayContentStart) {
        int i = arrayContentStart;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (Character.isWhitespace(c) || c == ',') {
                i++;
                continue;
            }
            if (c == ']') {
                return null;
            }
            if (c != '{') {
                return null;
            }
            int objectStart = i;
            int depth = 0;
            boolean inString = false;
            boolean escape = false;
            for (; i < json.length(); i++) {
                char ch = json.charAt(i);
                if (inString) {
                    if (escape) {
                        escape = false;
                    } else if (ch == '\\') {
                        escape = true;
                    } else if (ch == '"') {
                        inString = false;
                    }
                    continue;
                }
                if (ch == '"') {
                    inString = true;
                    continue;
                }
                if (ch == '{') {
                    depth++;
                } else if (ch == '}') {
                    depth--;
                    if (depth == 0) {
                        int endExclusive = i + 1;
                        return new ClosedSlice(json.substring(objectStart, endExclusive), endExclusive);
                    }
                }
            }
            return null;
        }
        return null;
    }

    record ClosedSlice(String json, int endExclusive) {}
}