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
package eu.interedition.collatex.dekker;

import eu.interedition.collatex.CollationAlgorithmFactory;
import eu.interedition.collatex.Token;
import eu.interedition.collatex.VariantGraph;
import eu.interedition.collatex.matching.EqualityTokenComparator;
import eu.interedition.collatex.simple.SimpleToken;
import eu.interedition.collatex.simple.SimpleWitness;
import eu.interedition.collatex.util.TableVariantGraphBuilder;
import eu.interedition.collatex.util.VariantGraphRanking;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class DekkerIntoExistingGraphTest {

    private DekkerAlgorithm algorithm;
    private SimpleWitness a;
    private SimpleWitness b;
    private SimpleWitness c;

    @Before
    public void setUp() {
        algorithm = (DekkerAlgorithm) CollationAlgorithmFactory.dekker(new EqualityTokenComparator());
        a = new SimpleWitness("A");
        b = new SimpleWitness("B");
        c = new SimpleWitness("C");
    }

    private static SimpleToken tok(SimpleWitness w, String t) {
        return new SimpleToken(w, t, t.toLowerCase());
    }

    private static List<Token> cell(Token... tokens) {
        return new ArrayList<>(Arrays.asList(tokens));
    }

    @SafeVarargs
    private static List<List<Token>> col(List<Token>... cells) {
        return new ArrayList<>(Arrays.asList(cells));
    }

    private static List<Token> witness(SimpleWitness w, String... words) {
        final List<Token> tokens = new ArrayList<>();
        for (String word : words) {
            tokens.add(tok(w, word));
        }
        w.setTokens(tokens);
        return tokens;
    }

    private static VariantGraph graphOf(List<SimpleWitness> witnesses, List<List<Token>> tokens) {
        final List<List<List<Token>>> table = new ArrayList<>();
        for (int i = 0; i < tokens.get(0).size(); i++) {
            final List<List<Token>> column = new ArrayList<>();
            for (List<Token> wt : tokens) {
                column.add(cell(wt.get(i)));
            }
            table.add(column);
        }
        return TableVariantGraphBuilder.build(witnesses, table);
    }

    private static List<VariantGraph.Vertex> vertices(VariantGraph g) {
        final List<VariantGraph.Vertex> result = new ArrayList<>();
        for (VariantGraph.Vertex v : g.vertices()) {
            if (v != g.getStart() && v != g.getEnd()) {
                result.add(v);
            }
        }
        return result;
    }

    private static VariantGraph.Vertex vertexOf(VariantGraph g, Token token) {
        return vertices(g).stream().filter(v -> v.tokens().contains(token)).findFirst().orElseThrow();
    }

    private static Map<VariantGraph.Vertex, Set<Token>> snapshot(VariantGraph g) {
        final Map<VariantGraph.Vertex, Set<Token>> result = new HashMap<>();
        for (VariantGraph.Vertex v : vertices(g)) {
            result.put(v, new HashSet<>(v.tokens()));
        }
        return result;
    }

    private static List<Token> path(VariantGraph g, SimpleWitness w) {
        final List<Token> result = new ArrayList<>();
        VariantGraph.Vertex v = g.getStart();
        while (v != g.getEnd()) {
            VariantGraph.Vertex next = null;
            for (Map.Entry<VariantGraph.Vertex, Set<eu.interedition.collatex.Witness>> e : v.outgoing().entrySet()) {
                if (e.getValue().contains(w)) {
                    next = e.getKey();
                    break;
                }
            }
            assertNotNull("path of " + w + " broken at " + v, next);
            v = next;
            for (Token t : v.tokens()) {
                if (t.getWitness() == w) {
                    result.add(t);
                }
            }
        }
        return result;
    }

    // Existing A "a que de", B "a ecclesia de", with que/ecclesia as separate readings in one column
    private VariantGraph queEcclesia(List<Token> at, List<Token> bt) {
        return graphOf(List.of(a, b), List.of(at, bt));
    }

    @Test
    public void newTokenJoinsEditorsColumn() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final VariantGraph.Vertex ecclesia = vertexOf(g, bt.get(1));
        final int before = vertices(g).size();

        final List<Token> ct = witness(c, "a", "ecclesia", "de");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertSame(ecclesia, vertexOf(g, ct.get(1)));
        assertTrue(ecclesia.tokens().contains(ct.get(1)));
        assertEquals(before, vertices(g).size());
    }

    @Test
    public void sameNormalizedFormNewTextJoinsVertex() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final VariantGraph.Vertex que = vertexOf(g, at.get(1));

        final SimpleToken cQue = new SimpleToken(c, "Que", "que");
        final List<Token> ct = new ArrayList<>(List.of(tok(c, "a"), cQue, tok(c, "de")));
        c.setTokens(ct);
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertSame(que, vertexOf(g, cQue));
    }

    @Test
    public void existingVerticesAndTokensAreUntouched() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final Map<VariantGraph.Vertex, Set<Token>> before = snapshot(g);

        final List<Token> ct = witness(c, "a", "quite", "ecclesia", "x", "de");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        final List<VariantGraph.Vertex> after = vertices(g);
        for (Map.Entry<VariantGraph.Vertex, Set<Token>> e : before.entrySet()) {
            assertTrue("vertex removed: " + e.getKey(), after.contains(e.getKey()));
            assertTrue("tokens lost: " + e.getKey(), e.getKey().tokens().containsAll(e.getValue()));
        }
        assertEquals(at, path(g, a));
        assertEquals(bt, path(g, b));
        assertEquals(ct, path(g, c));
    }

    @Test
    public void insertionGetsNewVertex() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final int before = vertices(g).size();
        final VariantGraph.Vertex va = vertexOf(g, at.get(0));
        final VariantGraph.Vertex vque = vertexOf(g, at.get(1));

        final List<Token> ct = witness(c, "a", "quite", "que", "de");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertEquals(before + 1, vertices(g).size());
        assertSame(va, vertexOf(g, ct.get(0)));
        assertSame(vque, vertexOf(g, ct.get(2)));
        final VariantGraph.Vertex quite = vertexOf(g, ct.get(1));
        assertEquals(Set.of(ct.get(1)), quite.tokens());
        final VariantGraphRanking ranking = VariantGraphRanking.of(g);
        assertTrue(ranking.apply(va) < ranking.apply(quite));
        assertTrue(ranking.apply(quite) < ranking.apply(vque));
    }

    @Test
    public void disjointWitnessAddsOnlyNewVertices() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final Map<VariantGraph.Vertex, Set<Token>> before = snapshot(g);

        final List<Token> ct = witness(c, "x", "y", "z");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertEquals(before.size() + ct.size(), vertices(g).size());
        for (Map.Entry<VariantGraph.Vertex, Set<Token>> e : before.entrySet()) {
            assertEquals(e.getValue(), e.getKey().tokens());
        }
        for (Token t : ct) {
            final VariantGraph.Vertex v = vertexOf(g, t);
            assertFalse(before.containsKey(v));
            assertEquals(Set.of(t), v.tokens());
        }
        assertEquals(at, path(g, a));
        assertEquals(bt, path(g, b));
        assertEquals(ct, path(g, c));
    }

    @Test
    public void identicalWitnessAddsNoVertices() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final int before = vertices(g).size();

        final List<Token> ct = witness(c, "a", "que", "de");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertEquals(before, vertices(g).size());
        for (int i = 0; i < at.size(); i++) {
            assertSame(vertexOf(g, at.get(i)), vertexOf(g, ct.get(i)));
        }
    }

    @Test
    public void transposedPhraseDoesNotMoveExistingVertices() {
        final List<Token> at = witness(a, "a", "b", "c", "d");
        final VariantGraph g = graphOf(List.of(a), List.of(at));
        final List<VariantGraph.Vertex> old = new ArrayList<>();
        for (Token t : at) {
            old.add(vertexOf(g, t));
        }

        final List<Token> ct = witness(c, "c", "d", "a", "b");
        algorithm.collate(g, List.of(at), List.of(ct));

        final VariantGraphRanking ranking = VariantGraphRanking.of(g);
        for (int i = 1; i < old.size(); i++) {
            assertTrue(ranking.apply(old.get(i - 1)) < ranking.apply(old.get(i)));
        }
        for (int i = 0; i < at.size(); i++) {
            assertSame(old.get(i), vertexOf(g, at.get(i)));
        }
        assertEquals(at, path(g, a));
        assertEquals(ct, path(g, c));
    }

    @Test
    public void rejectsEmptyAddition() {
        final List<Token> at = witness(a, "a", "que", "de");
        final List<Token> bt = witness(b, "a", "ecclesia", "de");
        final VariantGraph g = queEcclesia(at, bt);
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> algorithm.collate(g, List.of(at, bt), List.of(new ArrayList<Token>())));
        assertEquals("Empty witness", e.getMessage());
    }

    // --- graphs built from tables carry column slots. A new witness must never be aligned against their order ---

    private static VariantGraph table(List<SimpleWitness> witnesses, List<List<List<Token>>> columns) {
        return TableVariantGraphBuilder.build(witnesses, columns);
    }

    // Table "p | r1/r2 | q": A reads r1, B reads r2 in the same column.
    private VariantGraph variantColumn(List<Token> at, List<Token> bt) {
        return table(List.of(a, b), List.of(
            col(cell(at.get(0)), cell(bt.get(0))),
            col(cell(at.get(1)), cell(bt.get(1))),
            col(cell(at.get(2)), cell(bt.get(2)))));
    }

    @Test
    public void witnessReadingBothVariantsOfAColumnGetsANewColumnForTheSecond() {
        final List<Token> at = witness(a, "p", "r1", "q");
        final List<Token> bt = witness(b, "p", "r2", "q");
        final VariantGraph g = variantColumn(at, bt);
        final VariantGraph.Vertex p = vertexOf(g, at.get(0)), r1 = vertexOf(g, at.get(1)), r2 = vertexOf(g, bt.get(1)), q = vertexOf(g, at.get(2));

        final List<Token> ct = witness(c, "p", "r1", "r2", "q");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertSame(p, vertexOf(g, ct.get(0)));
        assertSame(r1, vertexOf(g, ct.get(1)));
        final VariantGraph.Vertex second = vertexOf(g, ct.get(2));
        assertEquals(Set.of(ct.get(2)), second.tokens());
        assertEquals(java.util.Optional.empty(), g.slotOf(second));
        assertSame(q, vertexOf(g, ct.get(3)));
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertTrue(r.apply(p) < r.apply(r1));
        assertEquals(r.apply(r1), r.apply(r2));
        assertTrue(r.apply(r1) < r.apply(second));
        assertTrue(r.apply(second) < r.apply(q));
        assertEquals(at, path(g, a));
        assertEquals(bt, path(g, b));
        assertEquals(ct, path(g, c));
    }

    @Test
    public void witnessReadingBothVariantsInReverseOrderGetsANewColumnForTheSecond() {
        final List<Token> at = witness(a, "p", "r1", "q");
        final List<Token> bt = witness(b, "p", "r2", "q");
        final VariantGraph g = variantColumn(at, bt);
        final VariantGraph.Vertex r1 = vertexOf(g, at.get(1)), r2 = vertexOf(g, bt.get(1)), q = vertexOf(g, at.get(2));

        final List<Token> ct = witness(c, "p", "r2", "r1", "q");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertSame(r2, vertexOf(g, ct.get(1)));
        final VariantGraph.Vertex second = vertexOf(g, ct.get(2));
        assertEquals(Set.of(ct.get(2)), second.tokens());
        assertSame(q, vertexOf(g, ct.get(3)));
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(r.apply(r1), r.apply(r2));
        assertTrue(r.apply(r2) < r.apply(second));
        assertTrue(r.apply(second) < r.apply(q));
        assertEquals(ct, path(g, c));
    }

    @Test
    public void witnessAgainstColumnOrderGetsNewVertexInsteadOfEarlierColumn() {
        // table: column 0 a0 (A only), column 1 b1 (B only), column 2 a2/b2; no path links columns 0 and 1
        final List<Token> at = witness(a, "a0", "a2");
        final List<Token> bt = witness(b, "b1", "b2");
        final VariantGraph g = table(List.of(a, b), List.of(
            col(cell(at.get(0)), cell()),
            col(cell(), cell(bt.get(0))),
            col(cell(at.get(1)), cell(bt.get(1)))));
        final VariantGraph.Vertex a0 = vertexOf(g, at.get(0)), b1 = vertexOf(g, bt.get(0));
        final VariantGraph.Vertex a2 = vertexOf(g, at.get(1)), b2 = vertexOf(g, bt.get(1));

        final List<Token> ct = witness(c, "b1", "a0", "a2");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        assertSame(b1, vertexOf(g, ct.get(0)));
        final VariantGraph.Vertex moved = vertexOf(g, ct.get(1));
        assertEquals(Set.of(ct.get(1)), moved.tokens());
        assertSame(a2, vertexOf(g, ct.get(2)));
        assertEquals(Set.of(at.get(0)), a0.tokens());
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertTrue(r.apply(a0) < r.apply(b1));
        assertTrue(r.apply(b1) < r.apply(moved));
        assertTrue(r.apply(moved) < r.apply(a2));
        assertEquals(r.apply(a2), r.apply(b2));
        assertEquals(ct, path(g, c));
    }

    @Test
    public void secondAdditionCannotAlignAgainstFirstAdditionsPlacement() {
        // A: w x y z in four columns; C inserts n between w and x; D reads y n z
        final List<Token> at = witness(a, "w", "x", "y", "z");
        final VariantGraph g = graphOf(List.of(a), List.of(at));
        final SimpleWitness d = new SimpleWitness("D");
        final List<Token> ct = witness(c, "w", "n", "x", "y", "z");
        final List<Token> dt = witness(d, "y", "n", "z");
        algorithm.collate(g, List.of(at), List.of(ct, dt));

        final VariantGraphRanking r = VariantGraphRanking.of(g);
        for (int i = 1; i < at.size(); i++) {
            assertTrue(r.apply(vertexOf(g, at.get(i - 1))) < r.apply(vertexOf(g, at.get(i))));
        }
        assertEquals(at, path(g, a));
        assertEquals(ct, path(g, c));
        assertEquals(dt, path(g, d));
    }

    @Test
    public void insertionAfterTheFirstTokenOfACellSharesARankWithItsSecond() {
        // Pinned, accepted behaviour: table "[x y]/[w] | q/q"; C = "x i q". The new token i ranks with y (A's cell is
        // split in output, B's w stays with x); no existing token changes column. Cells may be split (spec).
        final List<Token> at = witness(a, "x", "y", "q");
        final List<Token> bt = witness(b, "w", "q");
        final VariantGraph g = table(List.of(a, b), List.of(
            col(cell(at.get(0), at.get(1)), cell(bt.get(0))),
            col(cell(at.get(2)), cell(bt.get(1)))));
        final List<Token> ct = witness(c, "x", "i", "q");
        algorithm.collate(g, List.of(at, bt), List.of(ct));

        final VariantGraphRanking r = VariantGraphRanking.of(g);
        final VariantGraph.Vertex x = vertexOf(g, at.get(0)), y = vertexOf(g, at.get(1)), w = vertexOf(g, bt.get(0));
        final VariantGraph.Vertex i = vertexOf(g, ct.get(1)), q = vertexOf(g, at.get(2));
        assertSame(x, vertexOf(g, ct.get(0)));
        assertEquals(r.apply(x), r.apply(w));
        assertEquals(r.apply(y), r.apply(i));
        assertTrue(r.apply(y) < r.apply(q));
        assertSame(q, vertexOf(g, ct.get(2)));
    }

    @Test
    public void secondAdditionCannotAlignAgainstColumnOrderThroughTheFirst() {
        // table "a/- | -/b"; X = "u a" creates an unslotted u before a; Y = "b u" must not align u after b,
        // which would order column 1 before column 0
        final List<Token> at = witness(a, "a");
        final List<Token> bt = witness(b, "b");
        final VariantGraph g = table(List.of(a, b), List.of(col(cell(at.get(0)), cell()), col(cell(), cell(bt.get(0)))));
        final List<Token> xt = witness(c, "u", "a");
        final List<Token> yt = witness(new SimpleWitness("D"), "b", "u");
        algorithm.setMergeTranspositions(true);
        algorithm.collate(g, List.of(at, bt), List.of(xt, yt));

        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertTrue(r.apply(vertexOf(g, at.get(0))) < r.apply(vertexOf(g, bt.get(0))));
        assertEquals(xt, path(g, c));
    }
}
