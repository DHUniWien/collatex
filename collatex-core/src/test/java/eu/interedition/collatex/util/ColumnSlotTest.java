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
package eu.interedition.collatex.util;

import eu.interedition.collatex.Token;
import eu.interedition.collatex.VariantGraph;
import eu.interedition.collatex.VariantGraph.ColumnSlot;
import eu.interedition.collatex.VariantGraph.Vertex;
import eu.interedition.collatex.simple.SimpleToken;
import eu.interedition.collatex.simple.SimpleWitness;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class ColumnSlotTest {

    private final SimpleWitness a = new SimpleWitness("A");
    private final SimpleWitness b = new SimpleWitness("B");
    private final SimpleWitness c = new SimpleWitness("C");

    private final VariantGraph g = new VariantGraph();

    private Vertex vertex(SimpleWitness w, String t, ColumnSlot slot) {
        final Vertex v = g.add(new SimpleToken(w, t, t));
        if (slot != null) {
            g.assignSlot(v, slot);
        }
        return v;
    }

    // Connects the given vertices in sequence (start, vs..., end) for the given witnesses.
    private void path(Set<SimpleWitness> witnesses, Vertex... vs) {
        Vertex previous = g.getStart();
        for (Vertex v : vs) {
            g.connect(previous, v, Set.copyOf(witnesses));
            previous = v;
        }
        g.connect(previous, g.getEnd(), Set.copyOf(witnesses));
    }

    private static ColumnSlot slot(int column, int position) {
        return new ColumnSlot(column, position);
    }

    private List<Vertex> textVertices() {
        final List<Vertex> result = new ArrayList<>();
        for (Vertex v : g.vertices()) {
            if (v != g.getStart() && v != g.getEnd()) {
                result.add(v);
            }
        }
        return result;
    }

    @Test
    public void slotsAreOptional() {
        final Vertex x = vertex(a, "x", null);
        final Vertex y = vertex(a, "y", slot(3, 1));
        assertEquals(Optional.empty(), g.slotOf(x));
        assertEquals(Optional.of(slot(3, 1)), g.slotOf(y));
    }

    @Test
    public void unslottedGraphRanksByLongestPath() {
        final Vertex x = vertex(a, "x", null), y = vertex(a, "y", null), z = vertex(b, "z", null);
        path(Set.of(a), x, y);
        path(Set.of(b), z);
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(1, (int) r.apply(x));
        assertEquals(2, (int) r.apply(y));
        assertEquals(1, (int) r.apply(z));
        assertEquals(3, (int) r.apply(g.getEnd()));
    }

    @Test
    public void verticesWithTheSameSlotShareARank() {
        // A reaches column 1 directly, B only via column 0: longest path alone would separate them
        final Vertex b0 = vertex(b, "p", slot(0, 0));
        final Vertex a1 = vertex(a, "x", slot(1, 0)), b1 = vertex(b, "y", slot(1, 0));
        path(Set.of(a), a1);
        path(Set.of(b), b0, b1);
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(1, (int) r.apply(b0));
        assertEquals(2, (int) r.apply(a1));
        assertEquals(2, (int) r.apply(b1));
        assertTrue(r.apply(g.getEnd()) > 2);
    }

    @Test
    public void consecutiveColumnsWithoutConnectingPathGetIncreasingRanks() {
        final Vertex a0 = vertex(a, "x", slot(0, 0)), b1 = vertex(b, "y", slot(1, 0)), a2 = vertex(a, "z", slot(2, 0));
        path(Set.of(a), a0, a2);
        path(Set.of(b), b1);
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(1, (int) r.apply(a0));
        assertEquals(2, (int) r.apply(b1));
        assertEquals(3, (int) r.apply(a2));
        assertEquals(3, r.getByRank().size() - 2);
    }

    @Test
    public void columnRanksAfterTheLastPositionOfThePreviousColumn() {
        // A = [x y] in column 0, B = [z] only in column 1, no path between them
        final Vertex x = vertex(a, "x", slot(0, 0)), y = vertex(a, "y", slot(0, 1)), z = vertex(b, "z", slot(1, 0));
        path(Set.of(a), x, y);
        path(Set.of(b), z);
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertTrue(r.apply(z) > r.apply(y));
        assertTrue(r.apply(y) > r.apply(x));
    }

    @Test
    public void chainsOfUnequalLengthInOneColumn() {
        final Vertex a0 = vertex(a, "x", slot(0, 0)), a1 = vertex(a, "y", slot(0, 1)), a2 = vertex(a, "z", slot(0, 2));
        final Vertex b0 = vertex(b, "w", slot(0, 0));
        final Vertex n = vertex(a, "n", slot(1, 0));
        n.add(List.of(new SimpleToken(b, "n", "n")));
        path(Set.of(a), a0, a1, a2, n);
        path(Set.of(b), b0, n);
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(1, (int) r.apply(a0));
        assertEquals(1, (int) r.apply(b0));
        assertEquals(2, (int) r.apply(a1));
        assertEquals(3, (int) r.apply(a2));
        assertEquals(4, (int) r.apply(n));
    }

    @Test
    public void insertionOnOneVariantPathKeepsTheOldColumnTogether() {
        // old table: column 0 "p" (A, B); column 1 variants R1 (A) and R2 (B); column 2 "q" (A, B)
        final Vertex p = vertex(a, "p", slot(0, 0));
        p.add(List.of(new SimpleToken(b, "p", "p")));
        final Vertex r1 = vertex(a, "r1", slot(1, 0)), r2 = vertex(b, "r2", slot(1, 0));
        final Vertex q = vertex(a, "q", slot(2, 0));
        q.add(List.of(new SimpleToken(b, "q", "q")));
        path(Set.of(a), p, r1, q);
        path(Set.of(b), p, r2, q);
        // new witness C follows A but inserts an unslotted token before R1
        final Vertex x = vertex(c, "x", null);
        p.add(List.of(new SimpleToken(c, "p", "p")));
        r1.add(List.of(new SimpleToken(c, "r1", "r1")));
        q.add(List.of(new SimpleToken(c, "q", "q")));
        path(Set.of(c), p, x, r1, q);

        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(1, (int) r.apply(p));
        assertEquals(2, (int) r.apply(x));
        assertEquals(3, (int) r.apply(r1));
        assertEquals(3, (int) r.apply(r2));
        assertEquals(4, (int) r.apply(q));
        assertEquals(Set.of(x), r.getByRank().get(2));
    }

    @Test
    public void unslottedInsertionBetweenColumnsPushesLaterColumnsDownTogether() {
        // column 0 "p" (A only); column 1 variants a1 (A, after p) and b1 (B, no path from column 0)
        final Vertex p = vertex(a, "p", slot(0, 0));
        final Vertex a1 = vertex(a, "x", slot(1, 0)), b1 = vertex(b, "y", slot(1, 0));
        path(Set.of(a), p, a1);
        path(Set.of(b), b1);
        // new witness C: p, inserted token, then B's reading
        p.add(List.of(new SimpleToken(c, "p", "p")));
        b1.add(List.of(new SimpleToken(c, "y", "y")));
        final Vertex ins = vertex(c, "i", null);
        path(Set.of(c), p, ins, b1);
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(1, (int) r.apply(p));
        assertEquals(2, (int) r.apply(ins));
        assertEquals(3, (int) r.apply(a1));
        assertEquals(3, (int) r.apply(b1));
        assertEquals(Set.of(ins), r.getByRank().get(2));
        assertNotEquals(r.apply(ins), r.apply(a1));
    }

    @Test
    public void joinDoesNotFuseAcrossColumns() {
        final Vertex x = vertex(a, "x", slot(0, 0)), y = vertex(a, "y", slot(1, 0));
        path(Set.of(a), x, y);
        VariantGraph.JOIN.apply(g);
        assertEquals(2, textVertices().size());
    }

    @Test
    public void joinDoesNotFuseSlottedWithUnslotted() {
        final Vertex x = vertex(a, "x", slot(0, 0)), y = vertex(a, "y", null);
        path(Set.of(a), x, y);
        VariantGraph.JOIN.apply(g);
        assertEquals(2, textVertices().size());
    }

    @Test
    public void joinStillFusesChainPositionsWithinOneColumn() {
        final Vertex x = vertex(a, "x", slot(4, 0)), y = vertex(a, "y", slot(4, 1)), z = vertex(a, "z", slot(5, 0));
        path(Set.of(a), x, y, z);
        VariantGraph.JOIN.apply(g);
        final List<Vertex> vs = textVertices();
        assertEquals(2, vs.size());
        final Vertex joined = vs.stream().filter(v -> v.tokens().size() == 2).findFirst().orElseThrow();
        assertEquals(Optional.of(slot(4, 0)), g.slotOf(joined));
        assertEquals(Optional.of(slot(5, 0)), g.slotOf(vs.stream().filter(v -> v != joined).findFirst().orElseThrow()));
        final VariantGraphRanking r = VariantGraphRanking.of(g);
        assertEquals(r.apply(joined) + 1, (int) r.apply(z));
    }

    @Test
    public void joinStillFusesUnslottedVertices() {
        final Vertex x = vertex(a, "x", null), y = vertex(a, "y", null);
        path(Set.of(a), x, y);
        VariantGraph.JOIN.apply(g);
        assertEquals(1, textVertices().size());
    }

    @Test
    public void builderAssignsColumnAndPositionSlots() {
        final List<List<List<Token>>> table = List.of(
            List.of(List.of(new SimpleToken(a, "p", "p"), new SimpleToken(a, "q", "q")), List.of(new SimpleToken(b, "p", "p"))),
            List.of(List.of(), List.of(new SimpleToken(b, "r", "r"))));
        final VariantGraph built = TableVariantGraphBuilder.build(List.of(a, b), table);
        for (Vertex v : built.vertices()) {
            if (v == built.getStart() || v == built.getEnd()) {
                assertEquals(Optional.empty(), built.slotOf(v));
                continue;
            }
            final String t = ((SimpleToken) v.tokens().iterator().next()).getContent();
            final ColumnSlot expected = switch (t) {
                case "p" -> slot(0, 0);
                case "q" -> slot(0, 1);
                case "r" -> slot(1, 0);
                default -> throw new AssertionError(t);
            };
            assertEquals(t, Optional.of(expected), built.slotOf(v));
        }
    }
}
