package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import java.util.ArrayList;
import java.util.List;

/**
 * Function names invoked by {@code ${...}} expressions in a {@code formatString} template.
 * The grammar follows {@code @a2ui/web_core} {@code ExpressionParser} at the v1.0 pin: {@code \${} is a
 * literal, quoted strings are not interpolated, and {@code name(...)} is a call. Scanning stops at the
 * first syntax error and keeps the names found before it; the renderer rejects such a template whole.
 */
final class A2UiTemplateCalls {

    private static final int MAX_DEPTH = 100;

    private A2UiTemplateCalls() {
    }

    static List<String> in(String template) {
        List<String> names = new ArrayList<>();
        try {
            new Scanner(template, names).template(0);
        } catch (Malformed ignored) {
        }
        return names;
    }

    private static final class Malformed extends RuntimeException {
        private Malformed() {
            super(null, null, false, false);
        }
    }

    private static final class Scanner {
        private final String input;
        private final List<String> names;
        private int pos;

        private Scanner(String input, List<String> names) {
            this.input = input;
            this.names = names;
        }

        private void template(int depth) {
            while (!atEnd()) {
                if (input.startsWith("\\${", pos)) {
                    pos += 3;
                } else if (input.startsWith("${", pos)) {
                    pos += 2;
                    nested(interpolation(), depth + 1);
                } else {
                    pos++;
                }
            }
        }

        private void nested(String content, int depth) {
            if (depth > MAX_DEPTH) {
                throw new Malformed();
            }
            new Scanner(content, names).expression(depth);
        }

        private String interpolation() {
            int start = pos;
            int balance = 1;
            while (!atEnd() && balance > 0) {
                char c = input.charAt(pos++);
                if (c == '{') {
                    balance++;
                } else if (c == '}') {
                    balance--;
                } else if (c == '\'' || c == '"') {
                    skipQuoted(c);
                }
            }
            if (balance > 0) {
                throw new Malformed();
            }
            return input.substring(start, pos - 1);
        }

        private void expression(int depth) {
            if (depth > MAX_DEPTH) {
                throw new Malformed();
            }
            skipWhitespace();
            if (atEnd()) {
                return;
            }
            if (input.startsWith("${", pos)) {
                pos += 2;
                nested(interpolation(), depth + 1);
                return;
            }
            char c = input.charAt(pos);
            if (c == '\'' || c == '"') {
                pos++;
                skipQuoted(c);
                return;
            }
            if (numberStart()) {
                skipNumber();
                return;
            }
            if (keyword("true") || keyword("false") || keyword("null")) {
                return;
            }
            String token = pathOrIdentifier();
            skipWhitespace();
            if (!atEnd() && input.charAt(pos) == '(') {
                names.add(token);
                arguments(depth);
            }
        }

        private void arguments(int depth) {
            pos++;
            skipWhitespace();
            while (!atEnd() && input.charAt(pos) != ')') {
                identifier();
                skipWhitespace();
                expect(':');
                skipWhitespace();
                expression(depth + 1);
                skipWhitespace();
                if (!atEnd() && input.charAt(pos) == ',') {
                    pos++;
                    skipWhitespace();
                }
            }
            expect(')');
        }

        private String pathOrIdentifier() {
            int start = pos;
            if (!atEnd() && input.charAt(pos) == '@') {
                pos++;
                if (atEnd() || !(Character.isLetter(input.charAt(pos)) || input.charAt(pos) == '_')) {
                    throw new Malformed();
                }
                while (!atEnd() && (Character.isLetterOrDigit(input.charAt(pos)) || input.charAt(pos) == '_')) {
                    pos++;
                }
                return input.substring(start, pos);
            }
            while (!atEnd()) {
                char c = input.charAt(pos);
                if (Character.isUnicodeIdentifierPart(c) || c == '/' || c == '.' || c == '-') {
                    pos++;
                } else {
                    break;
                }
            }
            return input.substring(start, pos);
        }

        private void identifier() {
            while (!atEnd() && Character.isUnicodeIdentifierPart(input.charAt(pos))) {
                pos++;
            }
        }

        private void skipQuoted(char quote) {
            while (!atEnd()) {
                char c = input.charAt(pos++);
                if (c == '\\') {
                    pos++;
                } else if (c == quote) {
                    return;
                }
            }
            throw new Malformed();
        }

        private boolean numberStart() {
            int offset = pos;
            if (offset < input.length() && (input.charAt(offset) == '-' || input.charAt(offset) == '+')) {
                offset++;
            }
            if (offset < input.length() && Character.isDigit(input.charAt(offset))) {
                return true;
            }
            return offset + 1 < input.length()
                    && input.charAt(offset) == '.'
                    && Character.isDigit(input.charAt(offset + 1));
        }

        private void skipNumber() {
            if (input.charAt(pos) == '-' || input.charAt(pos) == '+') {
                pos++;
            }
            while (!atEnd() && (Character.isDigit(input.charAt(pos)) || input.charAt(pos) == '.')) {
                pos++;
            }
            if (!atEnd() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                pos++;
                if (!atEnd() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                    pos++;
                }
                while (!atEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
        }

        private boolean keyword(String word) {
            int end = pos + word.length();
            if (input.startsWith(word, pos)
                    && (end >= input.length() || !Character.isUnicodeIdentifierPart(input.charAt(end)))) {
                pos = end;
                return true;
            }
            return false;
        }

        private void expect(char expected) {
            if (atEnd() || input.charAt(pos) != expected) {
                throw new Malformed();
            }
            pos++;
        }

        private void skipWhitespace() {
            while (!atEnd() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        private boolean atEnd() {
            return pos >= input.length();
        }
    }
}
