package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererDataModel;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererToAgentMessage;

/**
 * One {@code POST /a2ui/actions} body: the renderer-to-agent envelope plus
 * optional transport metadata. {@code rendererDataModel} is {@code null} when
 * the client omitted {@code metadata.a2uiRendererDataModel}.
 */
public record A2UiActionsPost(
        A2UiRendererToAgentMessage envelope,
        A2UiRendererDataModel rendererDataModel) {

    public A2UiActionsPost {
        if (envelope == null) {
            throw new IllegalArgumentException("envelope is required");
        }
    }
}
