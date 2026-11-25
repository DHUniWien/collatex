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
import eu.interedition.collatex.simple.SimpleToken;
import eu.interedition.collatex.simple.SimpleWitness;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class TableVariantGraphBuilderTest {

    private final SimpleWitness a = new SimpleWitness("A");
    private final SimpleWitness b = new SimpleWitness("B");
    private final SimpleWitness c = new SimpleWitness("C");

    private static SimpleToken tok(SimpleWitness w, String t) {
        return new SimpleToken(w, t, t.toLowerCase());
    }

    private static SimpleToken tok(SimpleWitness w, String t, String n) {
        return new SimpleToken(w, t, n);
    }

    private static List<Token> cell(Token... tokens) {
        return new ArrayList<>(Arrays.asList(tokens));
    }

    @SafeVarargs
    private static List<List<Token>> col(List<Token>... cells) {
        return new ArrayList<>(Arrays.asList(cells));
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

    @Test
    public void sharedReadingIsOneVertex() {
        final SimpleToken ta = tok(a, "x"), tb = tok(b, "x");
        final VariantGraph g = TableVariantGraphBuilder.build(List.of(a, b), List.of(col(cell(ta), cell(tb))));
        final List<VariantGraph.Vertex> vs = vertices(g);
        assertEquals(1, vs.size());
        assertEquals(Set.of(ta, tb), vs.get(0).tokens());
    }

    @Test
    public void variantsInAColumnShareARank() {
        final SimpleToken a1 = tok(a, "a"), b1 = tok(b, "a"), c1 = tok(c, "a");
        final SimpleToken aq = tok(a, "que"), be = tok(b, "ecclesia"), cq = tok(c, "que");
        final SimpleToken a3 = tok(a, "de"), b3 = tok(b, "de"), c3 = tok(c, "de");
        final VariantGraph g = TableVariantGraphBuilder.build(List.of(a, b, c), List.of(
                col(cell(a1), cell(b1), cell(c1)),
                col(cell(aq), cell(be), cell(cq)),
                col(cell(a3), cell(b3), cell(c3))));
        final List<VariantGraph.Vertex> vs = vertices(g);
        assertEquals(4, vs.size());
        final VariantGraph.Vertex que = vs.stream().filter(v -> v.tokens().contains(aq)).findFirst().orElseThrow();
        final VariantGraph.Vertex ecc = vs.stream().filter(v -> v.tokens().contains(be)).findFirst().orElseThrow();
        assertEquals(Set.of(aq, cq), que.tokens());
        final VariantGraphRanking ranking = VariantGraphRanking.of(g);
        assertEquals(ranking.apply(que), ranking.apply(ecc));
    }

    @Test
    public void identicalCellsGroupOnTextAndNormalizedForm() {
        final SimpleToken ta = tok(a, "Que", "que"), tb = tok(b, "que", "que");
        final VariantGraph g = TableVariantGraphBuilder.build(List.of(a, b), List.of(col(cell(ta), cell(tb))));
        final List<VariantGraph.Vertex> vs = vertices(g);
        assertEquals(2, vs.size());
        final VariantGraphRanking ranking = VariantGraphRanking.of(g);
        assertEquals(ranking.apply(vs.get(0)), ranking.apply(vs.get(1)));
    }

    @Test
    public void multiTokenCellIsAChainThatJoinsBack() {
        final VariantGraph g = TableVariantGraphBuilder.build(List.of(a, b), List.of(
                col(cell(tok(a, "a"), tok(a, "b")), cell(tok(b, "a"), tok(b, "b")))));
        assertEquals(2, vertices(g).size());
        VariantGraph.JOIN.apply(g);
        final List<VariantGraph.Vertex> vs = vertices(g);
        assertEquals(1, vs.size());
        assertEquals(4, vs.get(0).tokens().size());
    }

    @Test
    public void unequalCellLengthsShareARankAfterJoin() {
        final SimpleToken ad = tok(a, "dignitatis"), bd = tok(b, "dignitatem"), be = tok(b, "et");
        final SimpleToken an = tok(a, "next"), bn = tok(b, "next");
        final VariantGraph g = TableVariantGraphBuilder.build(List.of(a, b), List.of(
                col(cell(ad), cell(bd, be)),
                col(cell(an), cell(bn))));
        VariantGraph.JOIN.apply(g);
        final List<VariantGraph.Vertex> vs = vertices(g);
        assertEquals(3, vs.size());
        final VariantGraphRanking ranking = VariantGraphRanking.of(g);
        final VariantGraph.Vertex va = vs.stream().filter(v -> v.tokens().contains(ad)).findFirst().orElseThrow();
        final VariantGraph.Vertex vb = vs.stream().filter(v -> v.tokens().contains(bd)).findFirst().orElseThrow();
        final VariantGraph.Vertex vn = vs.stream().filter(v -> v.tokens().contains(an)).findFirst().orElseThrow();
        assertEquals(ranking.apply(va), ranking.apply(vb));
        assertEquals(ranking.apply(va) + 1, (int) ranking.apply(vn));
    }

    @Test
    public void emptyCellSkipsThatWitness() {
        final SimpleToken a1 = tok(a, "x"), b1 = tok(b, "x");
        final SimpleToken a2 = tok(a, "y");
        final SimpleToken a3 = tok(a, "z"), b3 = tok(b, "z");
        final VariantGraph g = TableVariantGraphBuilder.build(List.of(a, b), List.of(
                col(cell(a1), cell(b1)),
                col(cell(a2), cell()),
                col(cell(a3), cell(b3))));
        assertTrue(g.witnesses().contains(b));
        final VariantGraph.Vertex y = vertices(g).stream().filter(v -> v.tokens().contains(a2)).findFirst().orElseThrow();
        assertFalse(y.witnesses().contains(b));
        final VariantGraph.Vertex x = vertices(g).stream().filter(v -> v.tokens().contains(a1)).findFirst().orElseThrow();
        final VariantGraph.Vertex z = vertices(g).stream().filter(v -> v.tokens().contains(a3)).findFirst().orElseThrow();
        assertTrue(x.outgoing().get(z).contains(b));
        assertEquals(List.of(a1, a2, a3), a.getTokens());
    }

    @Test
    public void rejectsWrongCellCountAndForeignToken() {
        assertThrows(IllegalArgumentException.class, () -> TableVariantGraphBuilder.build(
                List.of(a, b), List.of(col(cell(tok(a, "x"))))));
        assertThrows(IllegalArgumentException.class, () -> TableVariantGraphBuilder.build(
                List.of(a, b), List.of(col(cell(tok(a, "x")), cell(tok(a, "x"))))));
    }
}
