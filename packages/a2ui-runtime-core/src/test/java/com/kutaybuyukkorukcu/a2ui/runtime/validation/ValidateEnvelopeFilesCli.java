package com.kutaybuyukkorukcu.a2ui.runtime.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.ValidationMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Manual CLI for schema-checking captured SSE or JSON message arrays. Not part of CI.
 */
public final class ValidateEnvelopeFilesCli {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ValidateEnvelopeFilesCli() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: ValidateEnvelopeFilesCli <sse-file> [<json-messages-file> ...]");
            System.exit(2);
        }
        validateSseFile(Path.of(args[0]));
        for (int i = 1; i < args.length; i++) {
            validateMessagesFile(Path.of(args[i]));
        }
        System.out.println("VALIDATION_OK");
    }

    private static void validateSseFile(Path file) throws Exception {
        String body = Files.readString(file);
        for (JsonNode envelope : parseSseDataLines(body)) {
            assertValid(envelope, file + " SSE frame");
        }
    }

    private static void validateMessagesFile(Path file) throws Exception {
        JsonNode root = MAPPER.readTree(file.toFile());
        JsonNode messages = root.path("messages");
        if (!messages.isArray()) {
            int index = 0;
            assertValid(root, file + " root");
            return;
        }
        int index = 0;
        for (JsonNode message : messages) {
            assertValid(message, file + " messages[" + index + "]");
            index++;
        }
    }

    private static void assertValid(JsonNode envelope, String where) {
        Set<ValidationMessage> errors = A2UiPinnedV1EnvelopeSchema.validateEnvelope(envelope);
        if (!errors.isEmpty()) {
            throw new IllegalStateException(where + " failed schema: " + errors);
        }
    }

    private static List<JsonNode> parseSseDataLines(String body) throws Exception {
        List<JsonNode> envelopes = new ArrayList<>();
        String event = null;
        for (String raw : body.split("\n", -1)) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (line.startsWith("event:")) {
                event = line.substring(6).trim();
                continue;
            }
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring(5).trim();
            if (data.isEmpty() || "[DONE]".equals(data)) {
                continue;
            }
            if (event != null && Set.of("createSurface", "updateComponents", "updateDataModel", "deleteSurface",
                    "callRendererFunction", "agentFunctionResponse").contains(event)) {
                envelopes.add(MAPPER.readTree(data));
            }
        }
        return envelopes;
    }
}