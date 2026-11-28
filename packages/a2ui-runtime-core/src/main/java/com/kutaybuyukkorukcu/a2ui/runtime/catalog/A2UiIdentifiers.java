package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

import com.networknt.schema.regex.JoniRegularExpressionFactory;
import com.networknt.schema.regex.RegularExpression;

/**
 * UAX #31 identifiers for catalog function names, argument keys, and component ids.
 * The pattern is the one in vendored {@code Extensions.patternProperties} and in
 * {@code @a2ui/web_core} {@code isValidUax31Identifier}: {@code XID_Start} or {@code _},
 * then {@code XID_Continue}. Joni evaluates it because the JDK regex engine rejects
 * {@code \p{XID_Start}}. Event names are schema strings and are not checked here.
 */
public final class A2UiIdentifiers {

    public static final String INDEX_CALL = "@index";

    public static final String RENDERER_ONLY = "rendererOnly";
    public static final String AGENT_ONLY = "agentOnly";
    public static final String RENDERER_OR_AGENT = "rendererOrAgent";

    private static final RegularExpression UAX31 = JoniRegularExpressionFactory.getInstance()
            .getRegularExpression("^[\\p{XID_Start}_][\\p{XID_Continue}]*$");

    private A2UiIdentifiers() {
    }

    public static boolean isUax31(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        return UAX31.matches(value);
    }

    public static void requireUax31(String value, String what) {
        if (!isUax31(value)) {
            throw new A2UiIdentifierException(
                    what + " '" + value + "' must be a Unicode identifier (UAX #31)");
        }
    }
}
