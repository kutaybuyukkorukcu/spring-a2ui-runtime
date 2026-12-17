package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PostGenerateMessagesTest {

    @Test
    void uncommittedSurfaceWritesTheRenderedList() {
        List<A2UiMessage> rendered = List.of(
                new A2UiMessage.CreateSurface("main", "catalog"),
                new A2UiMessage.UpdateComponents("main", List.of()));

        assertThat(PostGenerateMessages.select(rendered, false)).containsExactlyElementsOf(rendered);
    }

    @Test
    void committedSurfaceWritesOnlyDataThatWasNotSent() {
        A2UiMessage.CreateSurface create = new A2UiMessage.CreateSurface("main", "catalog");
        A2UiMessage.UpdateComponents components = new A2UiMessage.UpdateComponents("main", List.of());
        A2UiMessage.UpdateDataModel data = new A2UiMessage.UpdateDataModel("main", "/", java.util.Map.of("k", "v"));

        assertThat(PostGenerateMessages.select(List.of(create, components, data), true))
                .containsExactly(data);
        assertThat(PostGenerateMessages.select(List.of(create, components), true)).isEmpty();
    }
}
