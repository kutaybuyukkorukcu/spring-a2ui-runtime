package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RenderA2UiArgumentCursorTest {

    private final RenderA2UiArgumentCursor cursor = new RenderA2UiArgumentCursor(new ObjectMapper());

    @Test
    void splitsInsideKeyStringAndNestedObjectYieldOneComponentPerClosedObjectInOrder() {
        String full = "{\"surfaceId\":\"main\",\"root\":\"root\",\"components\":["
                + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"],\"justify\":\"start\"},"
                + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Hello\",\"variant\":\"body\"}"
                + "]}";

        List<Map<String, Object>> first = cursor.appendFragment(full.substring(0, 42));
        List<Map<String, Object>> second = cursor.appendFragment(full.substring(42, 90));
        List<Map<String, Object>> third = cursor.appendFragment(full.substring(90, 130));
        List<Map<String, Object>> fourth = cursor.appendFragment(full.substring(130));

        assertThat(first).isEmpty();
        assertThat(second).isEmpty();
        assertThat(third).hasSize(1);
        assertThat(third.getFirst()).containsEntry("id", "root");
        assertThat(fourth).hasSize(1);
        assertThat(fourth.getFirst()).containsEntry("id", "title");
    }

    @Test
    void quotesAndBracesInsideTextValueDoNotCloseComponentEarly() {
        String json = "{\"components\":[{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Say {\\\"hi\\\"}\"}]}";
        List<Map<String, Object>> closed = cursor.appendFragment(json);
        assertThat(closed).hasSize(1);
        assertThat(closed.getFirst()).containsEntry("id", "title");
    }

    @Test
    void unclosedTailReportsNothingFurther() {
        cursor.appendFragment("{\"components\":[{\"id\":\"root\",\"component\":\"Column\"");
        assertThat(cursor.appendFragment(",\"children\":[")).isEmpty();
    }

    @Test
    void replaceWithCompleteDropsFragmentBufferAndReportsOnlyNewObjects() {
        cursor.appendFragment("{\"components\":[{\"id\":\"root\",\"component\":\"Column\",\"children\":[]}");
        List<Map<String, Object>> flushed = cursor.replaceWithComplete(
                "{\"components\":[{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"]},"
                        + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Hi\"}]}");
        assertThat(flushed).extracting(map -> map.get("id")).containsExactly("title");
    }

    @Test
    void nestedComponentsKeyInsideComponentIsIgnored() {
        String json = "{\"components\":[{\"id\":\"root\",\"component\":\"Column\",\"components\":[{\"id\":\"nested\"}]}]}";
        List<Map<String, Object>> closed = cursor.appendFragment(json);
        assertThat(closed).hasSize(1);
        assertThat(closed.getFirst()).containsEntry("id", "root");
    }
}