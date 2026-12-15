package com.worive.forma.client.editor;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.worive.forma.common.core.BlockVariant;

/** Counts block states as placed, preserving metadata such as orientation. */
public record BlockCounts(int total, List<Map.Entry<BlockVariant, Integer>> rows) {

    public static BlockCounts count(Stream<BlockVariant> blocks) {
        Map<BlockVariant, Integer> counts = blocks.filter(
            block -> !block.registry()
                .equals("minecraft:air"))
            .collect(Collectors.toMap(block -> block, block -> 1, Integer::sum));
        int total = counts.values()
            .stream()
            .mapToInt(Integer::intValue)
            .sum();
        return new BlockCounts(
            total,
            counts.entrySet()
                .stream()
                .sorted(
                    Map.Entry.<BlockVariant, Integer>comparingByValue()
                        .reversed()
                        .thenComparing(
                            entry -> entry.getKey()
                                .registry())
                        .thenComparingInt(
                            entry -> entry.getKey()
                                .metadata()))
                .map(entry -> Map.entry(entry.getKey(), entry.getValue()))
                .toList());
    }
}
