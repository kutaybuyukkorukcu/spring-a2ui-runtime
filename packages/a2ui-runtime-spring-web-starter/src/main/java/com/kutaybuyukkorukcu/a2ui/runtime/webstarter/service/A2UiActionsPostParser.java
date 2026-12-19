package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiEnvelopeException;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererDataModel;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererDataModelParser;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererToAgentParser;

/**
 * HTTP carrier for {@code POST /a2ui/actions}. The envelope stays a v1.0
 * renderer-to-agent object. Optional sibling {@code metadata} is transport
 * metadata, matching A2A {@code message.metadata}. Requests without
 * {@code metadata} parse as they did before this carrier.
 */
public final class A2UiActionsPostParser {

    static final String METADATA = "metadata";
    static final String RENDERER_DATA_MODEL = "a2uiRendererDataModel";

    private A2UiActionsPostParser() {
    }

    public static A2UiActionsPost parse(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw invalid("renderer-to-agent body must be a JSON object");
        }
        ObjectNode envelope = body.deepCopy();
        JsonNode metadata = envelope.remove(METADATA);
        A2UiRendererDataModel rendererDataModel = parseMetadata(metadata);
        return new A2UiActionsPost(A2UiRendererToAgentParser.parse(envelope), rendererDataModel);
    }

    private static A2UiRendererDataModel parseMetadata(JsonNode metadata) {
        if (metadata == null || metadata.isMissingNode()) {
            return null;
        }
        if (!metadata.isObject()) {
            throw invalid("metadata must be an object");
        }
        JsonNode dataModel = metadata.get(RENDERER_DATA_MODEL);
        if (dataModel == null || dataModel.isMissingNode() || dataModel.isNull()) {
            return null;
        }
        return A2UiRendererDataModelParser.parse(dataModel);
    }

    private static A2UiEnvelopeException invalid(String message) {
        return new A2UiEnvelopeException(A2UiErrorCode.INVALID_CLIENT_EVENT.code(), message);
    }
}
