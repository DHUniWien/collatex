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
import eu.interedition.collatex.Witness;
import eu.interedition.collatex.dekker.DekkerAlgorithm;
import eu.interedition.collatex.simple.SimpleToken;
import eu.interedition.collatex.simple.SimpleWitness;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ParallelSegmentationApparatusTest {

    private static List<Token> witness(SimpleWitness w, String text) {
        final List<Token> tokens = new ArrayList<>();
        for (String word : text.split(" ")) {
            tokens.add(new SimpleToken(w, word, word));
        }
        w.setTokens(tokens);
        return tokens;
    }

    // Each segment as "A:tok, B: C:tok," (sigla in order, a witness's tokens each followed by a comma).
    private static List<String> segments(VariantGraph graph) {
        final List<String> result = new ArrayList<>();
        ParallelSegmentationApparatus.generate(VariantGraphRanking.of(graph), new ParallelSegmentationApparatus.GeneratorCallback() {
            @Override
            public void start() {
            }

            @Override
            public void segment(SortedMap<Witness, Iterable<Token>> contents) {
                result.add(contents.entrySet().stream().map(e -> {
                    final StringBuilder sb = new StringBuilder(e.getKey().getSigil()).append(':');
                    e.getValue().forEach(t -> sb.append(((SimpleToken) t).getContent()).append(','));
                    return sb.toString();
                }).collect(Collectors.joining(" ")));
            }

            @Override
            public void end() {
            }
        });
        return result;
    }

    private static DekkerAlgorithm dekkerMergingTranspositions() {
        final DekkerAlgorithm algorithm = new DekkerAlgorithm();
        algorithm.setMergeTranspositions(true);
        return algorithm;
    }

    private static VariantGraph.Vertex vertexOf(VariantGraph graph, Token token) {
        for (VariantGraph.Vertex v : graph.vertices()) {
            if (v.tokens().contains(token)) {
                return v;
            }
        }
        throw new AssertionError("no vertex for " + token);
    }

    @Test
    public void slottedColumnIsNotSpreadByTranspositions() {
        // existing table: | p | enim (A) / ista (B) | y |
        final SimpleWitness a = new SimpleWitness("A");
        final SimpleWitness b = new SimpleWitness("B");
        final List<Token> at = witness(a, "p enim y");
        final List<Token> bt = witness(b, "p ista y");
        final List<List<List<Token>>> table = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            table.add(List.of(List.of(at.get(i)), List.of(bt.get(i))));
        }
        final VariantGraph graph = TableVariantGraphBuilder.build(List.of(a, b), table);

        final List<Token> ct = witness(new SimpleWitness("C"), "p th enim y");
        final List<Token> dt = witness(new SimpleWitness("D"), "p th enim ista y");
        dekkerMergingTranspositions().collate(graph, List.of(at, bt), List.of(ct, dt));

        // precondition: Dekker linked the old "enim" vertex to a transposed vertex
        assertFalse(vertexOf(graph, at.get(1)).transpositions().isEmpty());

        final List<String> segments = segments(graph);
        assertTrue(segments.toString(), segments.stream().anyMatch(s -> s.contains("A:enim,") && s.contains("B:ista,")));
    }

    @Test
    public void unslottedGraphStillSpreadsTranspositions() {
        final VariantGraph graph = new VariantGraph();
        dekkerMergingTranspositions().collate(graph, List.of(
            witness(new SimpleWitness("A"), "a b c"),
            witness(new SimpleWitness("B"), "c b a"),
            witness(new SimpleWitness("C"), "b a c")));

        // four ranks, five segments: the first rank is spread into "a" and the transposed "c"
        assertEquals(4, VariantGraphRanking.of(graph).asTable().size());
        assertEquals(List.of(
            "A:a, B: C:",
            "A: B:c, C:",
            "A:b, B:b, C:b,",
            "A: B:a, C:a,",
            "A:c, B: C:c,"), segments(graph));
    }
}
