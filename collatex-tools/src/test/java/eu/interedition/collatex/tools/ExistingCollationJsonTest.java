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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import eu.interedition.collatex.Token;
import eu.interedition.collatex.VariantGraph;
import eu.interedition.collatex.simple.SimpleToken;
import eu.interedition.collatex.simple.SimpleWitness;
import eu.interedition.collatex.util.TableVariantGraphBuilder;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import org.junit.Test;

public class ExistingCollationJsonTest {

    private static InputStream fixture(String name) throws IOException {
        return Files.newInputStream(Paths.get(System.getProperty("user.dir"), "src", "test", "fixtures", name + ".json"));
    }

    private static InputStream json(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertRejected(String s, String messagePart) {
        try {
            JsonProcessor.readExisting(json(s));
            fail("expected IOException for " + s);
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains(messagePart));
        }
    }

    @Test
    public void readsTokenisedFixture() throws Exception {
        final ExistingCollation c = JsonProcessor.readExisting(fixture("tokenised_coll"));
        assertEquals(13, c.witnesses().size());
        assertEquals(726, c.table().size());
        assertTrue(c.objectTokens());
        final int ba96 = c.witnesses().stream().map(w -> w.getSigil()).toList().indexOf("Ba96");
        assertTrue(ba96 >= 0);
        final Token first = c.table().get(0).get(ba96).get(0);
        assertTrue(first instanceof JsonProcessor.Token);
        assertEquals("Verbum", ((SimpleToken) first).getContent());
        assertEquals("1000", ((JsonProcessor.Token) first).getJsonNode().getString("id"));
        assertSame(c.witnesses().get(ba96), ((SimpleToken) first).getWitness());
    }

    @Test
    public void readsSegmentedFixture() throws Exception {
        final ExistingCollation c = JsonProcessor.readExisting(fixture("segmented_coll"));
        assertEquals(13, c.witnesses().size());
        assertEquals(455, c.table().size());
        assertFalse(c.objectTokens());
        assertEquals(15, c.table().get(0).get(0).size());
        final SimpleToken t = (SimpleToken) c.table().get(0).get(0).get(0);
        assertEquals("Sapiencia ", t.getContent());
        assertEquals("sapiencia", t.getNormalized());
        assertSame(c.witnesses().get(0), t.getWitness());
    }

    @Test
    public void nullAndEmptyCellsAreEmptyLists() throws Exception {
        final ExistingCollation c = JsonProcessor.readExisting(json(
            "{\"witnesses\":[\"A\",\"B\",\"C\"],\"table\":[[[\"x\"],null,[]],[[{\"t\":\"Y\"}],[\"y\"],null]]}"));
        assertEquals(2, c.table().size());
        assertTrue(c.table().get(0).get(1).isEmpty());
        assertTrue(c.table().get(0).get(2).isEmpty());
        assertTrue(c.table().get(1).get(2).isEmpty());
        assertTrue(c.objectTokens());
        assertEquals("y", ((SimpleToken) c.table().get(1).get(0).get(0)).getNormalized());
    }

    @Test
    public void rejectsMalformedInput() {
        assertRejected("[]", "Expecting JSON object");
        assertRejected("{\"witnesses\":[\"A\"]}", "'table'");
        assertRejected("{\"table\":[]}", "'witnesses'");
        assertRejected("{\"witnesses\":[\"A\",\"B\"],\"table\":[[[\"x\"]]]}", "Expected 2 cells");
        assertRejected("{\"witnesses\":[\"A\",\"A\"],\"table\":[[[\"x\"],[\"x\"]]]}", "Duplicate sigil");
        assertRejected("{\"witnesses\":[\"A\"],\"table\":[[[{\"n\":\"x\"}]]]}", "token content field 't'");
        assertRejected("{\"witnesses\":[1],\"table\":[]}", "textual witness sigil");
        assertRejected("{\"witnesses\":[\"A\"],\"table\":[[\"x\"]]}", "token array or null");
        assertRejected("{\"witnesses\":[\"A\"],\"table\":[[[1]]]}", "string or object");
    }

    @Test
    public void keepsSiglaUntrimmed() throws Exception {
        final ExistingCollation c = JsonProcessor.readExisting(json("{\"witnesses\":[\" A\",\"B \"],\"table\":[[[\"x\"],[\"x\"]]]}"));
        assertEquals(List.of(" A", "B "), c.witnesses().stream().map(SimpleWitness::getSigil).toList());
        assertRejected("{\"witnesses\":[\" \"],\"table\":[[[\"x\"]]]}", "Empty witness sigil");
    }

    @Test
    public void rejectsColumnWithoutTokens() {
        assertRejected("{\"witnesses\":[\"A\",\"B\"],\"table\":[[[\"x\"],[\"x\"]],[[],null],[[\"y\"],[]]]}", "Column 1 has no tokens");
    }

    @Test
    public void rejectsEmptyBareStringTokens() {
        assertRejected("{\"witnesses\":[\"A\"],\"table\":[[[\"\"]]]}", "Empty token");
        assertRejected("{\"witnesses\":[\"A\"],\"table\":[[[\" \"]]]}", "Empty token");
    }

    private static JsonObject parse(InputStream in) {
        try (JsonReader reader = Json.createReader(in)) {
            return reader.readObject();
        }
    }

    private static JsonObject parse(String s) {
        try (JsonReader reader = Json.createReader(new StringReader(s))) {
            return reader.readObject();
        }
    }

    private static String write(VariantGraph graph, boolean objectTokens) throws IOException {
        final StringWriter out = new StringWriter();
        JsonProcessor.write(graph, new PrintWriter(out), objectTokens);
        return out.toString();
    }

    private static void assertRoundTrips(String name, boolean join) throws Exception {
        final ExistingCollation c = JsonProcessor.readExisting(fixture(name));
        VariantGraph graph = TableVariantGraphBuilder.build(c.witnesses(), c.table());
        if (join) {
            graph = VariantGraph.JOIN.apply(graph);
        }
        final JsonObject written = parse(write(graph, c.objectTokens()));
        final JsonObject original = parse(fixture(name));
        assertEquals(original.getJsonArray("witnesses"), written.getJsonArray("witnesses"));
        final JsonArray expectedTable = original.getJsonArray("table");
        final JsonArray actualTable = written.getJsonArray("table");
        final StringBuilder diff = new StringBuilder();
        int shown = 0;
        for (int i = 0; i < Math.max(expectedTable.size(), actualTable.size()) && shown < 5; i++) {
            final Object e = i < expectedTable.size() ? expectedTable.get(i) : null;
            final Object a = i < actualTable.size() ? actualTable.get(i) : null;
            if (e == null || !e.equals(a)) {
                diff.append("\ncolumn ").append(i).append("\n  expected ").append(e).append("\n  actual   ").append(a);
                shown++;
            }
        }
        assertEquals("expected " + expectedTable.size() + " columns, got " + actualTable.size() + diff,
            expectedTable, actualTable);
    }

    @Test
    public void tokenisedFixtureRoundTrips() throws Exception {
        assertRoundTrips("tokenised_coll", false);
    }

    @Test
    public void segmentedFixtureRoundTrips() throws Exception {
        assertRoundTrips("segmented_coll", true);
    }

    @Test
    public void newSimpleTokensUseObjectFormWhenExistingDoes() throws Exception {
        final SimpleWitness a = new SimpleWitness("A");
        final SimpleWitness b = new SimpleWitness("B");
        final JsonObject node = Json.createObjectBuilder().add("t", "Verbum").add("n", "verbum").add("id", "1000").build();
        final Token existing = new JsonProcessor.Token(a, "Verbum", "verbum", node);
        final Token added = new SimpleToken(b, "Verbo", "verbo");
        final VariantGraph graph = TableVariantGraphBuilder.build(List.of(a, b), List.of(List.of(List.of(existing), List.of(added))));

        final JsonArray objectRow = parse(write(graph, true)).getJsonArray("table").getJsonArray(0);
        assertEquals(Json.createArrayBuilder().add(node).build(), objectRow.getJsonArray(0));
        assertEquals(Json.createArrayBuilder().add(Json.createObjectBuilder().add("t", "Verbo").add("n", "verbo")).build(),
            objectRow.getJsonArray(1));

        final JsonArray stringRow = parse(write(graph, false)).getJsonArray("table").getJsonArray(0);
        assertEquals(Json.createArrayBuilder().add(node).build(), stringRow.getJsonArray(0));
        assertEquals(Json.createArrayBuilder().add("Verbo").build(), stringRow.getJsonArray(1));
    }
}
