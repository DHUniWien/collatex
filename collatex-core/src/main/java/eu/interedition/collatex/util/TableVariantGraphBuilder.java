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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Reconstructs a VariantGraph from an alignment table (columns x witnesses, each cell a list of tokens).
// Graph vertices carry column slots to preserve relative rankings.
public class TableVariantGraphBuilder {

    private TableVariantGraphBuilder() {
    }

    public static VariantGraph build(List<SimpleWitness> witnesses, List<List<List<Token>>> table) {
        final int n = witnesses.size();
        final List<List<Token>> witnessTokens = new ArrayList<>();
        final List<VariantGraph.Vertex> previous = new ArrayList<>();
        final VariantGraph graph = new VariantGraph();
        for (int w = 0; w < n; w++) {
            witnessTokens.add(new ArrayList<>());
            previous.add(graph.getStart());
        }

        for (int c = 0; c < table.size(); c++) {
            final List<List<Token>> column = table.get(c);
            if (column.size() != n) {
                throw new IllegalArgumentException("Column has " + column.size() + " cells, expected " + n);
            }
            // group non-empty cells by the sequence of (content, normalized) of their tokens
            final Map<List<String>, List<Integer>> groups = new LinkedHashMap<>();
            for (int w = 0; w < n; w++) {
                final List<Token> cell = column.get(w);
                final List<String> key = new ArrayList<>();
                for (Token token : cell) {
                    if (token.getWitness() != witnesses.get(w)) {
                        throw new IllegalArgumentException("Token " + token + " does not belong to witness " + witnesses.get(w));
                    }
                    final SimpleToken st = (SimpleToken) token;
                    key.add(st.getContent());
                    key.add(st.getNormalized());
                }
                if (!cell.isEmpty()) {
                    groups.computeIfAbsent(key, k -> new ArrayList<>()).add(w);
                }
            }

            for (final List<Integer> members : groups.values()) {
                final int length = column.get(members.get(0)).size();
                final List<VariantGraph.Vertex> chain = new ArrayList<>();
                for (int i = 0; i < length; i++) {
                    VariantGraph.Vertex vertex = null;
                    for (int w : members) {
                        final Token token = column.get(w).get(i);
                        if (vertex == null) {
                            vertex = graph.add(token);
                        } else {
                            vertex.add(List.of(token));
                        }
                    }
                    graph.assignSlot(vertex, new VariantGraph.ColumnSlot(c, i));
                    chain.add(vertex);
                }
                for (int w : members) {
                    witnessTokens.get(w).addAll(column.get(w));
                    for (VariantGraph.Vertex vertex : chain) {
                        graph.connect(previous.get(w), vertex, Set.of(witnesses.get(w)));
                        previous.set(w, vertex);
                    }
                }
            }
        }

        for (int w = 0; w < n; w++) {
            graph.connect(previous.get(w), graph.getEnd(), Set.of(witnesses.get(w)));
            witnesses.get(w).setTokens(witnessTokens.get(w));
        }
        return graph;
    }
}
