package com.cinescout.logistics.shootorder;

import com.cinescout.logistics.shootorder.ShootOrder.Result;
import com.cinescout.logistics.shootorder.ShootingProblem.Block;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The expected answers come from {@code docs/shoot-order/worked-example.json}, written by
 * {@code tools/shoot_order_reference.py}: brute force and a constraint solver, neither of which shares a method with
 * the engine. What the engine claims beyond them (that its floor is a floor) is tested by trying to break it.
 */
class ShootOrderTest {

    @TestFactory
    Stream<DynamicTest> agreesWithTheReference() throws IOException {
        JsonNode cases = new ObjectMapper().readTree(fixture().toFile()).get("cases");
        assertThat(cases).hasSizeGreaterThan(40);
        return IntStream.range(0, cases.size()).mapToObj(cases::get)
                .map(example -> DynamicTest.dynamicTest(example.get("name").asText(), () -> check(example)));
    }

    private static void check(JsonNode example) {
        ShootingProblem problem = problem(example);
        JsonNode expected = example.get("expected");
        int[] now = inOrder(problem.blocks().size());
        assertThat(ShootOrder.cost(problem, now)).isEqualTo(expected.get("costNow").asLong());
        assertThat(ShootOrder.allowed(problem, now)).isEqualTo(expected.get("allowedNow").asBoolean());

        Result result = ShootOrder.solve(problem);

        assertThat(result.proven()).isTrue();
        if (expected.get("best").isNull()) {
            assertThat(result.order()).isNull();
            return;
        }
        assertThat(result.cost()).isEqualTo(expected.get("best").get("cost").asLong());
        assertThat(moved(problem, result.order())).isEqualTo(expected.get("best").get("moved").asInt());
        assertThat(ShootOrder.allowed(problem, result.order())).isTrue();
    }

    @Test
    void theFloorIsNeverAboveTheTrueBestAndTheSearchNeverBelowIt() {
        // Looking for a counterexample: one shoot whose best order beats the floor would make the panel's
        // "no order can cost less" a lie.
        Random random = new Random(39);
        int proven = 0;
        for (int i = 0; i < 1500; i++) {
            ShootingProblem problem = random(random, 2 + random.nextInt(9), 1 + random.nextInt(7));
            Result exact = ShootOrder.solve(problem);
            Result searched = ShootOrder.searched(problem);
            if (exact.order() == null) {
                assertThat(searched.order()).as("shoot %d", i).isNull();
                continue;
            }
            assertThat(searched.floor()).as("shoot %d", i).isLessThanOrEqualTo(exact.cost());
            if (searched.order() != null) {
                assertThat(searched.cost()).as("shoot %d", i).isGreaterThanOrEqualTo(exact.cost());
                assertThat(ShootOrder.allowed(problem, searched.order())).as("shoot %d", i).isTrue();
                if (searched.proven()) {
                    proven++;
                    assertThat(searched.cost()).as("shoot %d", i).isEqualTo(exact.cost());
                }
            }
        }
        assertThat(proven).isPositive();
    }

    @Test
    void theFloorHoldsWhenTheShootIsSplitIntoSeveralGroups() {
        Random random = new Random(1993);
        for (int i = 0; i < 12; i++) {
            ShootingProblem problem = random(random, 15 + random.nextInt(2), 6);
            Result exact = ShootOrder.solve(problem);
            Result searched = ShootOrder.searched(problem);
            if (exact.order() != null) {
                assertThat(searched.floor()).as("shoot %d", i).isLessThanOrEqualTo(exact.cost());
            }
        }
    }

    @Test
    void aShootTooBigToSolveIsImprovedAndNotCalledTheBestWithoutProof() {
        ShootingProblem problem = plain(new Random(7), 34, 12);
        int[] now = inOrder(34);

        Result result = ShootOrder.solve(problem);

        assertThat(result.order()).containsExactlyInAnyOrder(now);
        assertThat(result.cost()).isLessThan(ShootOrder.cost(problem, now));
        assertThat(result.floor()).isPositive().isLessThanOrEqualTo(result.cost());
        assertThat(result.proven()).isEqualTo(result.floor() == result.cost());
    }

    @Test
    void theSearchComesCloseWhereTheBestIsKnown() {
        // Nothing promises this for a bigger shoot, which is why the floor is shown; it guards the search against
        // getting quietly worse. Without its restarts it misses by up to 30% on shoots like these.
        Random random = new Random(11);
        for (int i = 0; i < 15; i++) {
            ShootingProblem problem = plain(random, 16, 8);
            assertThat((double) ShootOrder.searched(problem).cost()).as("shoot %d", i).isLessThanOrEqualTo(ShootOrder.solve(problem).cost() * 1.05);
        }
    }

    @Test
    void movesNothingWhenNothingWouldBeSaved() {
        // One person on the first two days and another on the last two: nobody waits, so every day stays.
        ShootingProblem problem = shoot(new long[] {100, 100}, new long[][] {{1}, {1}, {2}, {2}});

        assertThat(ShootOrder.solve(problem).order()).containsExactly(0, 1, 2, 3);
    }

    @Test
    void bringsSomebodysDaysTogether() {
        // Mara works the first and last of four days, Jones the two between: two days of waiting, and none if they swap.
        ShootingProblem problem = shoot(new long[] {500, 100}, new long[][] {{1}, {2}, {2}, {1}});

        assertThat(ShootOrder.cost(problem, inOrder(4))).isEqualTo(1000);
        assertThat(ShootOrder.solve(problem).cost()).isZero();
    }

    @Test
    void anEmptyShootHasNothingToOrder() {
        assertThat(ShootOrder.solve(shoot(new long[0], new long[0][])).order()).isEmpty();
    }

    @Test
    void moreCastThanFitInALongIsRefused() {
        assertThatThrownBy(() -> shoot(new long[63], new long[0][])).isInstanceOf(IllegalArgumentException.class);
    }

    // --- building shoots ---------------------------------------------------------------------------

    private static ShootingProblem shoot(long[] rates, long[][] cast) {
        boolean[] anywhere = new boolean[cast.length];
        Arrays.fill(anywhere, true);
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < cast.length; i++) {
            blocks.add(new Block(cast[i], -1, i, anywhere));
        }
        return new ShootingProblem(rates, blocks, new int[Math.max(0, cast.length - 1)], new boolean[cast.length][cast.length], false, false);
    }

    private static ShootingProblem plain(Random random, int days, int cast) {
        long[][] working = new long[days][1];
        for (long[] day : working) {
            for (int who = 0; who < cast; who++) {
                day[0] |= random.nextInt(4) == 0 ? 1L << who : 0;
            }
        }
        return shoot(random.longs(cast, 1, 50).toArray(), working);
    }

    /** A shoot with every rule there is, at random. */
    private static ShootingProblem random(Random random, int count, int cast) {
        int[] lengths = random.ints(count, 0, 6).map(roll -> roll == 0 ? 2 : 1).toArray();
        int days = Arrays.stream(lengths).sum();
        List<Block> blocks = new ArrayList<>();
        int at = 0;
        for (int length : lengths) {
            long[] working = random.longs(length, 0, 1L << cast).map(day -> day & random.nextLong()).toArray();
            boolean[] mayStart = new boolean[days];
            for (int day = 0; day < days; day++) {
                mayStart[day] = day == at || random.nextInt(8) > 0;
            }
            blocks.add(new Block(working, random.nextInt(4) - 1, at, mayStart));
            at += length;
        }
        boolean[][] tooClose = new boolean[count][count];
        for (boolean[] row : tooClose) {
            for (int b = 0; b < count; b++) {
                row[b] = random.nextInt(12) == 0;
            }
        }
        return new ShootingProblem(random.longs(cast, 0, 40).toArray(), blocks,
                random.ints(days - 1, 0, 6).map(roll -> roll < 4 ? 0 : roll - 3).toArray(), tooClose, random.nextInt(3) == 0, random.nextBoolean());
    }

    private static ShootingProblem problem(JsonNode example) {
        long[] rates = longs(example.get("rates"));
        int days = example.get("daysOffAfter").size() + 1;
        List<Block> blocks = new ArrayList<>();
        int at = 0;
        for (JsonNode block : example.get("blocks")) {
            long[] cast = new long[block.get("cast").size()];
            for (int day = 0; day < cast.length; day++) {
                for (long who : longs(block.get("cast").get(day))) {
                    cast[day] |= 1L << who;
                }
            }
            boolean[] mayStart = new boolean[days];
            for (long day : longs(block.get("mayStart"))) {
                mayStart[(int) day] = true;
            }
            blocks.add(new Block(cast, block.get("venue").asInt(), at, mayStart));
            at += cast.length;
        }
        boolean[][] tooClose = new boolean[blocks.size()][blocks.size()];
        for (JsonNode pair : example.get("tooClose")) {
            tooClose[pair.get(0).asInt()][pair.get(1).asInt()] = true;
        }
        return new ShootingProblem(rates, blocks, Arrays.stream(longs(example.get("daysOffAfter"))).mapToInt(Math::toIntExact).toArray(),
                tooClose, example.get("venueTogether").asBoolean(), example.get("payDaysOff").asBoolean());
    }

    private static long[] longs(JsonNode array) {
        return IntStream.range(0, array.size()).mapToLong(i -> array.get(i).asLong()).toArray();
    }

    private static int moved(ShootingProblem problem, int[] order) {
        int moved = 0;
        int at = 0;
        for (int b : order) {
            moved += at == problem.blocks().get(b).startNow() ? 0 : 1;
            at += problem.blocks().get(b).cast().length;
        }
        return moved;
    }

    private static int[] inOrder(int size) {
        return IntStream.range(0, size).toArray();
    }

    /** Outside the Maven module on purpose: Python writes this one copy, and Java and TypeScript both read it. */
    static Path fixture() {
        for (Path at = Path.of("").toAbsolutePath(); at != null; at = at.getParent()) {
            Path file = at.resolve("docs/shoot-order/worked-example.json");
            if (Files.exists(file)) {
                return file;
            }
        }
        throw new IllegalStateException("docs/shoot-order/worked-example.json is missing");
    }
}
