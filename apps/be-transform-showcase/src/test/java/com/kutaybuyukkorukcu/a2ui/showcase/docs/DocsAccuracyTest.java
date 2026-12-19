package com.kutaybuyukkorukcu.a2ui.showcase.docs;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Host-facing docs name runtime types, error codes, and files. This fails when
 * a backticked {@code A2Ui*} type or its member does not load, an error code is absent from
 * the code holders, or a relative Markdown link does not resolve.
 *
 * <p>Migration guides, {@code CHANGELOG.md}, and ADRs document removed names, so
 * those files are excluded from the name and link scan. The ADR 004 rule trace
 * is read on its own: each named test class and method must exist in library test sources.
 */
class DocsAccuracyTest {

    /**
     * Same shape as an error code, and not one: response-format modes,
     * configuration keys, and a template spec id.
     */
    private static final Set<String> NOT_ERROR_CODES = Set.of(
            "JSON_OBJECT",
            "JSON_SCHEMA",
            "OPS_APPROVAL",
            "OPENAI_API_KEY",
            "OPENAI_MODEL",
            "OPENAI_REASONING_EFFORT",
            "GROQ_API_KEY",
            "OPENAI_BASE_URL",
            "VITE_A2UI_GENERATION_MODE");

    private static final Pattern CODE_SPAN = Pattern.compile("`([^`\\n]+)`");
    private static final Pattern TYPE_REF = Pattern.compile(
            "\\b(A2Ui[A-Z][A-Za-z0-9]*)(?:\\.([A-Za-z_][A-Za-z0-9_]*))?");
    private static final Pattern ERROR_CODE = Pattern.compile("[A-Z][A-Z0-9]*(_[A-Z0-9]+)+");
    private static final Pattern QUOTED_CODE = Pattern.compile("\"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)\"");
    private static final Pattern LINK = Pattern.compile(
            "\\[[^\\]]*]\\((<[^>]+>|[^)\\s]+)(?:\\s+(?:\"[^\"]*\"|'[^']*'))?\\)");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.+?)\\s*$");
    private static final Pattern TEST_REF = Pattern.compile("`([A-Z][A-Za-z0-9]*)\\.([a-z][A-Za-z0-9]*)`");
    private static final Pattern TEST_CLASS = Pattern.compile(
            "(?m)^(?:public\\s+|protected\\s+)?(?:final\\s+|abstract\\s+)?class\\s+([A-Z][A-Za-z0-9]*)\\b");

    @Test
    void hostFacingDocsMatchTheRuntime() throws IOException {
        Path root = repoRoot();
        List<Path> files = scannedFiles(root);
        assertThat(files)
                .extracting(path -> relative(root, path))
                .contains("README.md", "docs/rest-api.md", "docs/guides/hosting-actions.md")
                .doesNotContain(
                        "CHANGELOG.md",
                        "docs/guides/migrating-to-v0.9.1.md",
                        "docs/guides/migrating-to-v1.0.md",
                        "docs/adr/005-verification-framework.md");

        Map<String, List<Class<?>>> types = loadTypes();
        assertThat(types).as("library classes on the showcase classpath").isNotEmpty();
        Set<String> codes = heldErrorCodes(types.values(), root);

        List<String> problems = new ArrayList<>();
        for (Path file : files) {
            String markdown = Files.readString(file);
            String visible = blankFences(markdown);
            String[] lines = visible.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].replace("\r", "");
                checkTypes(relative(root, file), i + 1, line, types, problems);
                checkErrorCodes(relative(root, file), i + 1, line, codes, problems);
                checkLinks(root, file, i + 1, line, problems);
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void adr004RuleTraceNamesExistingTests() throws IOException {
        Path root = repoRoot();
        String markdown = Files.readString(root.resolve("docs/adr/004-action-and-function-identity.md"));
        List<String> problems = new ArrayList<>();
        List<String> refs = ruleTraceRefs(markdown, problems);
        assertThat(refs).as("ADR 004 rule trace").isNotEmpty();

        Map<String, String> sources = testSources(root);
        for (String ref : refs) {
            int dot = ref.indexOf('.');
            String type = ref.substring(0, dot);
            String method = ref.substring(dot + 1);
            String source = sources.get(type);
            if (source == null) {
                problems.add(ref + ": test class is not declared under packages/**/src/test/java");
                continue;
            }
            if (!methodDeclared(source, method)) {
                problems.add(ref + ": method is missing");
            } else if (!declaresTestMethod(source, method)) {
                problems.add(ref + ": is not a @Test, @ParameterizedTest, @RepeatedTest, or @Property method");
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void classNameReadsTheJarEntry() {
        String url = "jar:file:/repo/com/kutaybuyukkorukcu/a2ui/runtime/core.jar!/"
                + "com/kutaybuyukkorukcu/a2ui/runtime/catalog/A2UiCatalogContribution.class";
        assertThat(className(url))
                .isEqualTo("com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution");
    }

    private static void checkTypes(
            String file, int line, String text, Map<String, List<Class<?>>> types, List<String> problems) {
        Matcher spans = CODE_SPAN.matcher(text);
        while (spans.find()) {
            Matcher refs = TYPE_REF.matcher(spans.group(1));
            while (refs.find()) {
                String typeName = refs.group(1);
                String member = refs.group(2);
                List<Class<?>> loaded = types.getOrDefault(typeName, List.of());
                if (loaded.isEmpty()) {
                    problems.add(file + ":" + line + ": backticked type `" + typeName + "` does not load");
                    continue;
                }
                if (member != null && loaded.stream().noneMatch(type -> memberExists(type, member))) {
                    problems.add(file + ":" + line + ": `" + typeName + "." + member
                            + "` is not a member of a loaded " + typeName);
                }
            }
        }
    }

    private static boolean memberExists(Class<?> type, String member) {
        for (Class<?> nested : type.getDeclaredClasses()) {
            if (nested.getSimpleName().equals(member)) {
                return true;
            }
        }
        for (Method method : type.getMethods()) {
            if (method.getName().equals(member)) {
                return true;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(member)) {
                return true;
            }
        }
        for (Field field : type.getFields()) {
            if (field.getName().equals(member)) {
                return true;
            }
        }
        for (Field field : type.getDeclaredFields()) {
            if (field.getName().equals(member)) {
                return true;
            }
        }
        return false;
    }

    private static void checkErrorCodes(
            String file, int line, String text, Set<String> codes, List<String> problems) {
        Matcher spans = CODE_SPAN.matcher(text);
        while (spans.find()) {
            String token = spans.group(1).trim();
            if (!ERROR_CODE.matcher(token).matches() || NOT_ERROR_CODES.contains(token)) {
                continue;
            }
            if (!codes.contains(token)) {
                problems.add(file + ":" + line + ": error code `" + token
                        + "` is missing from A2UiActionErrorCodes and the other code holders");
            }
        }
    }

    private static void checkLinks(Path root, Path file, int line, String text, List<String> problems)
            throws IOException {
        Matcher links = LINK.matcher(text);
        while (links.find()) {
            String dest = links.group(1);
            if (dest.startsWith("<") && dest.endsWith(">") && dest.length() >= 2) {
                dest = dest.substring(1, dest.length() - 1);
            }
            if (dest.startsWith("https://") || dest.startsWith("http://")
                    || dest.startsWith("mailto:") || dest.startsWith("//")) {
                continue;
            }
            int hash = dest.indexOf('#');
            String pathPart = hash >= 0 ? dest.substring(0, hash) : dest;
            String fragment = hash >= 0 ? dest.substring(hash + 1) : "";
            pathPart = URLDecoder.decode(pathPart, StandardCharsets.UTF_8);
            Path target = pathPart.isEmpty()
                    ? file
                    : file.getParent().resolve(pathPart).normalize();
            String where = relative(root, file) + ":" + line;
            if (!target.startsWith(root)) {
                problems.add(where + ": link `" + dest + "` leaves the repository");
                continue;
            }
            if (!Files.exists(target)) {
                problems.add(where + ": link `" + dest + "` does not resolve");
                continue;
            }
            if (!fragment.isEmpty() && target.getFileName().toString().endsWith(".md")) {
                Set<String> anchors = headingAnchors(Files.readString(target));
                if (!anchors.contains(fragment)) {
                    problems.add(where + ": link `" + dest + "` has no heading `" + fragment + "`");
                }
            }
        }
    }

    private static Set<String> headingAnchors(String markdown) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Set<String> anchors = new LinkedHashSet<>();
        for (String raw : blankFences(markdown).split("\n", -1)) {
            Matcher heading = HEADING.matcher(raw.replace("\r", ""));
            if (!heading.matches()) {
                continue;
            }
            String anchor = slug(heading.group(1));
            if (anchor.isEmpty()) {
                continue;
            }
            int seen = counts.merge(anchor, 1, Integer::sum);
            anchors.add(seen == 1 ? anchor : anchor + "-" + (seen - 1));
        }
        return anchors;
    }

    private static String slug(String heading) {
        String text = heading.trim().replaceAll("\\s+#+$", "");
        text = text.toLowerCase(Locale.ROOT).replaceAll("[^\\w\\s-]", "");
        return text.trim().replaceAll("\\s+", "-");
    }

    private static String blankFences(String markdown) {
        String[] lines = markdown.split("\n", -1);
        boolean fence = false;
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].stripLeading().replace("\r", "");
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                fence = !fence;
                lines[i] = "";
                continue;
            }
            if (fence) {
                lines[i] = "";
            }
        }
        return String.join("\n", lines);
    }

    private static Map<String, List<Class<?>>> loadTypes() throws IOException {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(loader);
        Map<String, List<Class<?>>> bySimpleName = new LinkedHashMap<>();
        for (Resource resource : resolver.getResources("classpath*:com/kutaybuyukkorukcu/a2ui/**/*.class")) {
            String url = resource.getURL().toExternalForm();
            if (url.contains("/test-classes/") || url.contains("/src/test/")) {
                continue;
            }
            String className = className(url);
            if (className == null) {
                continue;
            }
            try {
                Class<?> type = Class.forName(className, false, loader);
                String simple = type.getSimpleName();
                if (simple.isEmpty() || !Character.isJavaIdentifierStart(simple.charAt(0))) {
                    continue;
                }
                bySimpleName.computeIfAbsent(simple, key -> new ArrayList<>()).add(type);
            } catch (ClassNotFoundException | LinkageError ex) {
                // A class that does not load is absent, so a doc that names it fails.
            }
        }
        return bySimpleName;
    }

    private static String className(String url) {
        String entry = url;
        int bang = entry.lastIndexOf("!/");
        if (bang >= 0) {
            entry = entry.substring(bang + 2);
        }
        int query = entry.indexOf('?');
        if (query >= 0) {
            entry = entry.substring(0, query);
        }
        int start = entry.indexOf("com/kutaybuyukkorukcu/a2ui/");
        if (start < 0 || !entry.endsWith(".class")) {
            return null;
        }
        String binary = entry.substring(start, entry.length() - ".class".length());
        return binary.replace('/', '.');
    }

    /**
     * Codes from {@code A2UiErrorCode}, every {@code *ErrorCode} / {@code *ErrorCodes}
     * holder ({@code A2UiActionErrorCodes}, {@code SurfaceErrorCodes}), static final
     * strings whose name is the code, and code literals in runtime main sources
     * ({@code ACTION_FAILED} has no field).
     */
    private static Set<String> heldErrorCodes(Collection<List<Class<?>>> types, Path root) throws IOException {
        Set<String> codes = new TreeSet<>();
        for (List<Class<?>> group : types) {
            for (Class<?> type : group) {
                if (type.getName().startsWith("com.kutaybuyukkorukcu.a2ui.runtime.")) {
                    collectFields(type, codes);
                }
            }
        }
        collectLiterals(root, codes);
        return codes;
    }

    private static void collectFields(Class<?> type, Set<String> codes) {
        boolean holder = type.getSimpleName().endsWith("ErrorCode") || type.getSimpleName().endsWith("ErrorCodes");
        if (type.isEnum() && "A2UiErrorCode".equals(type.getSimpleName())) {
            for (Object constant : type.getEnumConstants()) {
                Enum<?> value = (Enum<?>) constant;
                codes.add(value.name());
                try {
                    Method code = type.getMethod("code");
                    if (code.invoke(value) instanceof String text) {
                        codes.add(text);
                    }
                } catch (ReflectiveOperationException ex) {
                    // This enum has no code() accessor.
                }
            }
        }
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) {
                continue;
            }
            try {
                field.setAccessible(true);
                if (!(field.get(null) instanceof String text)) {
                    continue;
                }
                if (holder) {
                    codes.add(field.getName());
                    codes.add(text);
                } else if (Modifier.isFinal(field.getModifiers())
                        && field.getName().equals(text)
                        && ERROR_CODE.matcher(text).matches()) {
                    codes.add(text);
                }
            } catch (ReflectiveOperationException | LinkageError ex) {
                // An unreadable field is not a holder.
            }
        }
    }

    private static void collectLiterals(Path root, Set<String> codes) throws IOException {
        Path packages = root.resolve("packages");
        if (!Files.isDirectory(packages)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(packages)) {
            List<Path> sources = walk
                    .filter(path -> path.toString().replace('\\', '/').contains("/src/main/java/"))
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .toList();
            for (Path source : sources) {
                Matcher matcher = QUOTED_CODE.matcher(Files.readString(source));
                while (matcher.find()) {
                    codes.add(matcher.group(1));
                }
            }
        }
    }

    private static List<Path> scannedFiles(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        files.add(root.resolve("README.md"));
        files.add(root.resolve("docs/rest-api.md"));
        try (Stream<Path> guides = Files.list(root.resolve("docs/guides"))) {
            guides.filter(path -> path.getFileName().toString().endsWith(".md")).forEach(files::add);
        }
        files.removeIf(DocsAccuracyTest::excluded);
        files.sort(Comparator.comparing(Path::toString));
        return files;
    }

    private static boolean excluded(Path path) {
        String name = path.getFileName().toString();
        if ("CHANGELOG.md".equals(name) || name.startsWith("migrating-")) {
            return true;
        }
        String rel = path.toString().replace('\\', '/');
        return rel.contains("/docs/adr/");
    }

    /**
     * Rows under {@code ### Rule trace}. The header is skipped. Each other row names one test.
     */
    private static List<String> ruleTraceRefs(String markdown, List<String> problems) {
        List<String> refs = new ArrayList<>();
        boolean inTrace = false;
        String[] lines = markdown.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].replace("\r", "").stripTrailing();
            if (!inTrace) {
                if ("### Rule trace".equals(line)) {
                    inTrace = true;
                }
                continue;
            }
            if (line.startsWith("#")) {
                break;
            }
            if (!line.startsWith("|") || line.contains("---")) {
                continue;
            }
            String where = "docs/adr/004-action-and-function-identity.md:" + (i + 1);
            if (line.contains("Rule") && line.contains("Test") && testRefs(line).isEmpty()) {
                continue;
            }
            List<String> named = testRefs(line);
            if (named.size() != 1) {
                problems.add(where + ": rule trace row names " + named.size() + " tests");
                continue;
            }
            refs.add(named.get(0));
        }
        if (!inTrace) {
            problems.add("docs/adr/004-action-and-function-identity.md: missing ### Rule trace");
        }
        return refs;
    }

    private static List<String> testRefs(String line) {
        List<String> refs = new ArrayList<>();
        Matcher matcher = TEST_REF.matcher(line);
        while (matcher.find()) {
            refs.add(matcher.group(1) + "." + matcher.group(2));
        }
        return refs;
    }

    private static Map<String, String> testSources(Path root) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        Path packages = root.resolve("packages");
        try (Stream<Path> walk = Files.walk(packages)) {
            List<Path> files = walk
                    .filter(path -> path.toString().replace('\\', '/').contains("/src/test/java/"))
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .toList();
            for (Path file : files) {
                String source = Files.readString(file);
                Matcher matcher = TEST_CLASS.matcher(source);
                while (matcher.find()) {
                    sources.putIfAbsent(matcher.group(1), source);
                }
            }
        }
        return sources;
    }

    private static boolean methodDeclared(String source, String method) {
        return Pattern.compile("(?m)^[ \\t]*void\\s+" + Pattern.quote(method) + "\\s*\\(").matcher(source).find();
    }

    private static boolean declaresTestMethod(String source, String method) {
        Matcher matcher = Pattern.compile("(?m)^[ \\t]*void\\s+" + Pattern.quote(method) + "\\s*\\(").matcher(source);
        while (matcher.find()) {
            if (testAnnotated(source.substring(0, matcher.start()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean testAnnotated(String before) {
        String[] lines = before.split("\n", -1);
        int index = lines.length - 1;
        while (index >= 0 && lines[index].isBlank()) {
            index--;
        }
        boolean annotated = false;
        while (index >= 0) {
            String line = lines[index].strip();
            if (line.startsWith("@")) {
                if (line.startsWith("@Test")
                        || line.startsWith("@Property")
                        || line.startsWith("@ParameterizedTest")
                        || line.startsWith("@RepeatedTest")) {
                    annotated = true;
                }
                index--;
                continue;
            }
            if (line.endsWith("(") || line.endsWith(",") || line.equals(")") || line.startsWith(")")) {
                index--;
                continue;
            }
            break;
        }
        return annotated;
    }

    private static Path repoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            if (Files.isDirectory(dir.resolve("docs/guides"))
                    && Files.isRegularFile(dir.resolve("README.md"))
                    && Files.isRegularFile(dir.resolve("pom.xml"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("repo root not found from " + Path.of("").toAbsolutePath());
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }
}
