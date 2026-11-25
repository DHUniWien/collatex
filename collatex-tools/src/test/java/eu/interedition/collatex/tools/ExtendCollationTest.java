/*
 * Copyright (c) 2026 The Interedition Development Group.
 *
 * This file is part of CollateX.
 *
 * CollateX is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * CollateX is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with CollateX.  If not, see <http://www.gnu.org/licenses/>.
 */
package eu.interedition.collatex.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import eu.interedition.collatex.simple.SimplePatternTokenizer;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.GnuParser;
import org.apache.commons.cli.ParseException;
import org.junit.Rule;
import org.junit.Test;
import org.junit.contrib.java.lang.system.SystemOutRule;
import org.junit.rules.TemporaryFolder;

public class ExtendCollationTest {

    @Rule public final SystemOutRule systemOut = new SystemOutRule().enableLog().mute();

    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    private static String fixture(String id) {
        return Paths.get(System.getProperty("user.dir"), "src", "test", "fixtures", id + ".json").toString();
    }

    private static JsonObject readJson(String s) {
        try (JsonReader reader = Json.createReader(new StringReader(s))) {
            return reader.readObject();
        }
    }

    private static JsonObject readJsonFile(String path) throws IOException {
        return readJson(Files.readString(Path.of(path), StandardCharsets.UTF_8));
    }

    private JsonObject run(String... args) throws Exception {
        final CommandLine commandLine = new GnuParser().parse(CollateX.OPTIONS, args);
        CollationPipe.start(commandLine);
        return readJson(systemOut.getLog());
    }

    private static List<String> sigla(JsonObject collation) {
        return collation.getJsonArray("witnesses").getValuesAs(JsonString.class).stream()
            .map(JsonString::getString).collect(Collectors.toList());
    }

    // Keep track of where a token is in the table
    private record Placed(JsonValue token, int column, int position) {
    }

    // Tokens of a witness in table order
    private static List<Placed> tokensOf(JsonObject collation, String sigil) {
        final int w = sigla(collation).indexOf(sigil);
        assertTrue("witness " + sigil + " missing", w >= 0);
        final List<Placed> tokens = new ArrayList<>();
        final JsonArray table = collation.getJsonArray("table");
        for (int c = 0; c < table.size(); c++) {
            final JsonValue cell = table.getJsonArray(c).get(w);
            if (cell.getValueType() == JsonValue.ValueType.ARRAY) {
                final JsonArray cellTokens = (JsonArray) cell;
                for (int p = 0; p < cellTokens.size(); p++) {
                    tokens.add(new Placed(cellTokens.get(p), c, p));
                }
            }
        }
        return tokens;
    }

    private static String text(JsonValue token) {
        return token.getValueType() == JsonValue.ValueType.STRING
            ? ((JsonString) token).getString()
            : ((JsonObject) token).getString("t");
    }

    private static void assertExistingPreserved(JsonObject oldCollation, JsonObject newCollation) {
        final List<String> oldWitnesses = sigla(oldCollation);
        assertTrue(sigla(newCollation).containsAll(oldWitnesses));

        // old slot (column, position) -> output columns of the tokens in that slot
        final Map<List<Integer>, Set<Integer>> slotColumns = new HashMap<>();
        for (String sigil : oldWitnesses) {
            final List<Placed> before = tokensOf(oldCollation, sigil);
            final List<Placed> after = tokensOf(newCollation, sigil);
            // (a)
            assertEquals("token sequence of " + sigil,
                before.stream().map(Placed::token).toList(), after.stream().map(Placed::token).toList());
            for (int i = 0; i < before.size(); i++) {
                slotColumns.computeIfAbsent(List.of(before.get(i).column(), before.get(i).position()), k -> new HashSet<>())
                    .add(after.get(i).column());
            }
        }
        // (b)
        slotColumns.forEach((slot, columns) ->
            assertEquals("old slot " + slot + " is spread over output columns " + columns, 1, columns.size()));

        // (c): slots in old order map to non-decreasing output columns, strictly increasing across old columns
        final List<List<Integer>> slots = new ArrayList<>(slotColumns.keySet());
        slots.sort((a, b) -> a.get(0).equals(b.get(0)) ? a.get(1) - b.get(1) : a.get(0) - b.get(0));
        for (int i = 1; i < slots.size(); i++) {
            final List<Integer> prev = slots.get(i - 1);
            final List<Integer> next = slots.get(i);
            final int prevColumn = slotColumns.get(prev).iterator().next();
            final int nextColumn = slotColumns.get(next).iterator().next();
            if (prev.get(0).equals(next.get(0))) {
                assertTrue("order of " + prev + " and " + next, prevColumn <= nextColumn);
            } else {
                assertTrue("order of " + prev + " and " + next, prevColumn < nextColumn);
            }
        }
    }

    private static List<String> expectedContentTokens(String content) {
        return SimplePatternTokenizer.BY_WS_OR_PUNCT.apply(content).toList();
    }

    private static void assertNewWitnessText(JsonObject collation, String sigil, String content) {
        assertEquals("tokens of " + sigil, expectedContentTokens(content),
            tokensOf(collation, sigil).stream().map(p -> text(p.token())).toList());
    }

    private String writeNewWitnesses(String... sigilAndContent) throws IOException {
        final var witnesses = Json.createArrayBuilder();
        for (int i = 0; i < sigilAndContent.length; i += 2) {
            witnesses.add(Json.createObjectBuilder().add("id", sigilAndContent[i]).add("content", sigilAndContent[i + 1]));
        }
        final File file = tmp.newFile();
        Files.writeString(file.toPath(), Json.createObjectBuilder().add("witnesses", witnesses).build().toString());
        return file.getPath();
    }

    private String writeFile(String content) throws IOException {
        final File file = tmp.newFile();
        Files.writeString(file.toPath(), content);
        return file.getPath();
    }

    private JsonObject runToFile(String... args) throws Exception {
        final File out = tmp.newFile();
        final String[] all = Arrays.copyOf(args, args.length + 2);
        all[args.length] = "-o";
        all[args.length + 1] = out.getPath();
        CollationPipe.start(new GnuParser().parse(CollateX.OPTIONS, all));
        return readJsonFile(out.getPath());
    }

    // The subset of the output table restricted to the old witnesses, to check prior collation preservation
    private static JsonArray projectOnto(JsonObject collation, List<String> oldWitnesses) {
        final List<Integer> indices = oldWitnesses.stream().map(sigla(collation)::indexOf).toList();
        final var table = Json.createArrayBuilder();
        for (JsonValue column : collation.getJsonArray("table")) {
            final var projected = Json.createArrayBuilder();
            boolean empty = true;
            for (int i : indices) {
                final JsonArray cell = ((JsonArray) column).getJsonArray(i);
                empty &= cell.isEmpty();
                projected.add(cell);
            }
            if (!empty) {
                table.add(projected);
            }
        }
        return table.build();
    }

    private static String segmentedContent(String sigil) throws IOException {
        return readJsonFile(fixture("segmented_new")).getJsonArray("witnesses").getValuesAs(JsonObject.class).stream()
            .filter(w -> w.getString("id").equals(sigil)).findFirst().orElseThrow().getString("content");
    }

    @Test
    public void tokenisedUseCase() throws Exception {
        final JsonObject result = run("-t", "--base", fixture("tokenised_coll"), fixture("tokenised_new"));

        final JsonObject old = readJsonFile(fixture("tokenised_coll"));
        assertExistingPreserved(old, result);

        final Set<JsonValue> oldTokens = new HashSet<>();
        for (String sigil : sigla(old)) {
            tokensOf(old, sigil).forEach(p -> oldTokens.add(p.token()));
        }
        for (String sigil : sigla(result)) {
            for (Placed p : tokensOf(result, sigil)) {
                assertEquals(JsonValue.ValueType.OBJECT, p.token().getValueType());
                if (((JsonObject) p.token()).containsKey("id")) {
                    assertTrue("unknown token with id: " + p.token(), oldTokens.contains(p.token()));
                }
            }
        }
        final List<Placed> newTokens = tokensOf(result, "Tla001");
        assertEquals(534, newTokens.size());
        for (Placed p : newTokens) {
            assertEquals(Set.of("t", "n"), ((JsonObject) p.token()).keySet());
        }
        final JsonArray inputTokens = readJsonFile(fixture("tokenised_new")).getJsonArray("witnesses")
            .getJsonObject(0).getJsonArray("tokens");
        assertEquals(inputTokens.stream().toList(), newTokens.stream().map(Placed::token).toList());

        final List<String> sigla = sigla(result);
        assertEquals(14, sigla.size());
        assertTrue(sigla.indexOf("Tla001") > sigla.indexOf("Sg524"));
        assertTrue(sigla.containsAll(List.of("Mü11475", "Mü22405", "Mü28315", "MüU151")));
    }

    @Test
    public void segmentedUseCase() throws Exception {
        final JsonObject result = run("--base", fixture("segmented_coll"), fixture("segmented_new"));
        final JsonObject old = readJsonFile(fixture("segmented_coll"));
        assertExistingPreserved(old, result);

        final JsonArray table = result.getJsonArray("table");
        for (JsonValue column : table) {
            for (JsonValue cell : (JsonArray) column) {
                for (JsonValue token : (JsonArray) cell) {
                    assertEquals(JsonValue.ValueType.STRING, token.getValueType());
                }
            }
        }

        final List<String> sigla = sigla(result);
        assertEquals(15, sigla.size());
        assertTrue(sigla.containsAll(List.of("Tla001", "Wi3181")));
        assertNewWitnessText(result, "Tla001", segmentedContent("Tla001"));
        assertNewWitnessText(result, "Wi3181", segmentedContent("Wi3181"));

        // the old cell "... proposicione duo tanguntur" is split - "tres" gets its own column
        final int tla = sigla.indexOf("Tla001");
        JsonArray tresColumn = null;
        for (JsonValue column : table) {
            final JsonArray tlaCell = ((JsonArray) column).getJsonArray(tla);
            if (tlaCell.stream().anyMatch(t -> text(t).trim().equals("tres"))) {
                tresColumn = (JsonArray) column;
                break;
            }
        }
        assertNotNull(tresColumn);
        assertEquals(List.of("tres"), tresColumn.getJsonArray(tla).stream().map(t -> text(t).trim()).toList());
        for (JsonValue cell : tresColumn) {
            for (JsonValue token : (JsonArray) cell) {
                assertFalse(Set.of("proposicione", "tanguntur").contains(text(token).trim()));
            }
        }
    }

    @Test
    public void twoAdditionsWithTheSameText() throws Exception {
        final String content = segmentedContent("Tla001");
        final JsonObject result = run("--base", fixture("segmented_coll"), writeNewWitnesses("New1", content, "New2", content));
        assertExistingPreserved(readJsonFile(fixture("segmented_coll")), result);
        assertNewWitnessText(result, "New1", content);
        assertNewWitnessText(result, "New2", content);
        // identical texts are fully aligned with each other
        final List<Integer> first = tokensOf(result, "New1").stream().map(Placed::column).toList();
        final List<Integer> second = tokensOf(result, "New2").stream().map(Placed::column).toList();
        assertEquals(first, second);
    }

    @Test
    public void secondAdditionReversesAPhraseOfTheFirst() throws Exception {
        final String content = segmentedContent("Tla001");
        final String phrase = "Primum est ipsius theologie dignitas singularis";
        assertTrue(content.contains(phrase));
        final String reversed = content.replace(phrase, "singularis dignitas theologie ipsius est Primum");
        final JsonObject result = run("--base", fixture("segmented_coll"), writeNewWitnesses("New1", content, "New2", reversed));
        assertExistingPreserved(readJsonFile(fixture("segmented_coll")), result);
        assertNewWitnessText(result, "New1", content);
        assertNewWitnessText(result, "New2", reversed);
    }

    @Test
    public void readsBaseFromStandardInput() throws Exception {
        final InputStream stdin = System.in;
        try {
            System.setIn(new ByteArrayInputStream(Files.readAllBytes(Path.of(fixture("segmented_coll")))));
            final JsonObject result = run("--base", "-", fixture("segmented_new"));
            assertExistingPreserved(readJsonFile(fixture("segmented_coll")), result);
            assertTrue(sigla(result).containsAll(List.of("Tla001", "Wi3181")));
        } finally {
            System.setIn(stdin);
        }
    }

    private void assertRejected(Class<? extends Exception> type, String messagePart, String... args) throws Exception {
        try {
            run(args);
            fail("expected " + type.getSimpleName());
        } catch (Exception e) {
            if (!type.isInstance(e)) {
                throw e;
            }
            assertTrue(e.getMessage(), e.getMessage().contains(messagePart));
        }
    }

    @Test
    public void secondAdditionCannotAlignAgainstColumnOrderThroughTheFirst() throws Exception {
        final String base = "{\"witnesses\":[\"W1\",\"W2\"],\"table\":[[[\"a\"],[]],[[],[\"b\"]]]}";
        final JsonObject old = readJson(base);
        final JsonObject result = runToFile("-t", "--base", writeFile(base), writeNewWitnesses("X", "u a", "Y", "b u"));
        assertExistingPreserved(old, result);
        assertEquals(old.getJsonArray("table"), projectOnto(result, sigla(old)));
        assertNewWitnessText(result, "X", "u a");
        assertNewWitnessText(result, "Y", "b u");
    }

    @Test
    public void randomisedAdditionsKeepTheBase() throws Exception {
        final String[] vocabulary = {"a", "b", "c", "d"};
        for (long seed = 0; seed < 1000; seed++) {
            final Random random = new Random(seed);
            final int witnessCount = 2 + random.nextInt(2);
            final int columnCount = 2 + random.nextInt(5);
            final List<String> oldSigla = new ArrayList<>();
            final List<List<String>> texts = new ArrayList<>();
            for (int w = 0; w < witnessCount; w++) {
                oldSigla.add("W" + w);
                texts.add(new ArrayList<>());
            }
            final var table = Json.createArrayBuilder();
            for (int c = 0; c < columnCount; c++) {
                final var column = Json.createArrayBuilder();
                final int filled = random.nextInt(witnessCount);
                for (int w = 0; w < witnessCount; w++) {
                    if (w == filled || random.nextInt(4) > 0) {
                        final String word = vocabulary[random.nextInt(vocabulary.length)];
                        texts.get(w).add(word);
                        column.add(Json.createArrayBuilder().add(word));
                    } else {
                        column.add(Json.createArrayBuilder());
                    }
                }
                table.add(column);
            }
            if (texts.stream().anyMatch(List::isEmpty)) {
                continue;
            }
            final String base = Json.createObjectBuilder()
                .add("witnesses", Json.createArrayBuilder(oldSigla))
                .add("table", table).build().toString();

            final int additionCount = 2 + random.nextInt(2);
            final String[] additions = new String[2 * additionCount];
            for (int n = 0; n < additionCount; n++) {
                final List<String> words = new ArrayList<>(texts.get(random.nextInt(witnessCount)));
                switch (random.nextInt(3)) {
                    case 0 -> { // random text
                        words.clear();
                        for (int i = 1 + random.nextInt(6); i > 0; i--) {
                            words.add(vocabulary[random.nextInt(vocabulary.length)]);
                        }
                    }
                    case 1 -> { // a copy with one change
                        final int i = random.nextInt(words.size());
                        words.set(i, vocabulary[random.nextInt(vocabulary.length)]);
                    }
                    default -> { // a copy with a transposed phrase
                        if (words.size() > 2) {
                            final int i = random.nextInt(words.size() - 1);
                            final int length = 1 + random.nextInt(Math.min(2, words.size() - i - 1));
                            final List<String> phrase = new ArrayList<>(words.subList(i, i + length));
                            words.subList(i, i + length).clear();
                            words.addAll(random.nextInt(words.size() + 1), phrase);
                        }
                    }
                }
                additions[2 * n] = "X" + n;
                additions[2 * n + 1] = String.join(" ", words);
            }

            final String context = "seed " + seed + ": " + base + " + " + Arrays.toString(additions);
            final JsonObject result;
            try {
                result = runToFile("-t", "--base", writeFile(base), writeNewWitnesses(additions));
            } catch (Exception e) {
                throw new AssertionError(context, e);
            }
            assertEquals(context, readJson(base).getJsonArray("table"), projectOnto(result, oldSigla));
        }
    }

    @Test
    public void rejectsIdsOnNewTokens() throws Exception {
        final String base = writeFile("{\"witnesses\":[\"A\",\"B\"],\"table\":"
            + "[[[{\"t\":\"x\",\"n\":\"x\",\"id\":\"r1\"}],[{\"t\":\"q\",\"n\":\"q\",\"id\":\"r2\"}]]]}");
        final String additions = writeFile("{\"witnesses\":[{\"id\":\"N\",\"tokens\":"
            + "[{\"t\":\"x\",\"id\":\"r1\"},{\"t\":\"q\",\"id\":\"r2\"}]}]}");
        assertRejected(IllegalArgumentException.class, "New witness 'N' has a token with an 'id'", "--base", base, additions);
    }

    @Test
    public void rejectsUnsupportedOptions() throws Exception {
        assertRejected(ParseException.class, "--base does not support the -s option",
            "-s", fixture("segmented_new"), "--base", fixture("segmented_coll"), fixture("segmented_new"));
        assertRejected(ParseException.class, "--base does not support the -xml option",
            "-xml", "--base", fixture("segmented_coll"), fixture("segmented_new"));
        assertRejected(ParseException.class, "--base does not support the -xp option",
            "-xp", "//w", "--base", fixture("segmented_coll"), fixture("segmented_new"));
    }

    @Test
    public void rejectsDuplicateSigil() throws Exception {
        assertRejected(IllegalArgumentException.class, "Sg524",
            "--base", fixture("segmented_coll"), writeNewWitnesses("Tla001", "a b c", "Sg524", "d e f"));
    }

    @Test
    public void rejectsEmptyNewWitness() throws Exception {
        final File file = tmp.newFile();
        Files.writeString(file.toPath(), "{\"witnesses\": [{\"id\": \"Empty1\", \"tokens\": []}]}");
        assertRejected(IllegalArgumentException.class, "Empty1", "--base", fixture("segmented_coll"), file.getPath());
    }

    @Test
    public void rejectsExistingWitnessWithoutTokens() throws Exception {
        final File base = tmp.newFile();
        Files.writeString(base.toPath(), "{\"witnesses\": [\"A\", \"Gone\"], \"table\": [[[\"a\"], []], [[\"b\"], null]]}");
        assertRejected(IllegalArgumentException.class, "Existing witness 'Gone' has no tokens",
            "--base", base.getPath(), writeNewWitnesses("New1", "a b"));
    }

    @Test
    public void rejectsNonDekkerAlgorithm() throws Exception {
        assertRejected(ParseException.class, "--base is only supported with the dekker algorithm",
            "-a", "needleman-wunsch", "--base", fixture("segmented_coll"), fixture("segmented_new"));
        final File file = tmp.newFile();
        Files.writeString(file.toPath(), "{\"algorithm\": \"medite\", \"witnesses\": [{\"id\": \"New1\", \"content\": \"a b\"}]}");
        assertRejected(ParseException.class, "--base is only supported with the dekker algorithm",
            "--base", fixture("segmented_coll"), file.getPath());
    }

    @Test
    public void rejectsNonJsonFormat() throws Exception {
        assertRejected(ParseException.class, "json", "-f", "csv", "--base", fixture("segmented_coll"), fixture("segmented_new"));
    }

    @Test
    public void rejectsMissingNewWitnesses() throws Exception {
        assertRejected(ParseException.class, "exactly one", "--base", fixture("segmented_coll"));
    }

    @Test
    public void rejectsTwoNewWitnessInputs() throws Exception {
        assertRejected(ParseException.class, "exactly one", "--base", fixture("segmented_coll"), fixture("segmented_new"), fixture("tokenised_new"));
    }

    @Test
    public void rejectsBothInputsFromStandardInput() throws Exception {
        assertRejected(ParseException.class, "standard input", "--base", "-", "-");
    }
}
