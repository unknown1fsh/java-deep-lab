package com.javadeeplab.javacore.money.service.impl;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The Java code each experiment runs, kept small so the source panel can show it whole. Every method computes its
 * values when it is called; the expected values are what a person counting money writes on paper.
 */
final class MoneyExamples {

    /** One expression, the value the JVM produced for it (or the exception it threw), and the expected value. */
    record Line(String expression, Object value, String expected) {}

    private static final List<BigDecimal> HALVES =
            List.of(new BigDecimal("0.125"), new BigDecimal("0.135"), new BigDecimal("0.145"), new BigDecimal("0.155"));

    private MoneyExamples() {}

    static List<Line> doubleSum() {
        double sum = 0.1 + 0.2;
        return List.of(new Line("double sum = 0.1 + 0.2", sum, "0.3"), new Line("sum == 0.3", sum == 0.3, "true"));
    }

    static List<Line> doubleLoop() {
        double total = 0;
        for (int i = 0; i < 10; i++) {
            total += 0.10;
        }
        return List.of(
                new Line("double total = 0; 10 × (total += 0.10)", total, "1.0"),
                new Line("total == 1.0", total == 1.0, "true"));
    }

    static List<Line> bigDecimalFromDouble() {
        BigDecimal tenth = new BigDecimal(0.1);
        return List.of(
                new Line("new BigDecimal(0.1)", tenth, "0.1"),
                new Line("new BigDecimal(0.1).add(new BigDecimal(0.2))", tenth.add(new BigDecimal(0.2)), "0.3"));
    }

    static List<Line> bigDecimalFromString() {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < 10; i++) {
            total = total.add(new BigDecimal("0.10"));
        }
        return List.of(
                new Line(
                        "new BigDecimal(\"0.1\").add(new BigDecimal(\"0.2\"))",
                        new BigDecimal("0.1").add(new BigDecimal("0.2")),
                        "0.3"),
                new Line("BigDecimal.valueOf(0.1)", BigDecimal.valueOf(0.1), "0.1"),
                new Line("BigDecimal total = ZERO; 10 × (total = total.add(new BigDecimal(\"0.10\")))", total, "1.00"));
    }

    static List<Line> equalsVsCompareTo() {
        BigDecimal a = new BigDecimal("2.0");
        BigDecimal b = new BigDecimal("2.00");
        return List.of(
                new Line("new BigDecimal(\"2.0\").equals(new BigDecimal(\"2.00\"))", a.equals(b), "true"),
                new Line(
                        "new BigDecimal(\"2.0\").compareTo(new BigDecimal(\"2.00\")) == 0",
                        a.compareTo(b) == 0,
                        "true"),
                new Line(
                        "new HashSet<>(List.of(2.0, 2.00)).size()   // as BigDecimal",
                        new HashSet<>(List.of(a, b)).size(),
                        "1"));
    }

    static List<Line> divideNonTerminating() {
        Object result;
        try {
            result = new BigDecimal("10").divide(new BigDecimal("3"));
        } catch (ArithmeticException e) {
            result = e;
        }
        return List.of(new Line("new BigDecimal(\"10\").divide(new BigDecimal(\"3\"))", result, "3.33"));
    }

    static List<Line> divideWithScale() {
        BigDecimal ten = new BigDecimal("10");
        BigDecimal three = new BigDecimal("3");
        return List.of(
                new Line(
                        "ten.divide(three, 2, RoundingMode.HALF_EVEN)",
                        ten.divide(three, 2, RoundingMode.HALF_EVEN),
                        "3.33"),
                new Line("ten.divide(three, MathContext.DECIMAL64)", ten.divide(three, MathContext.DECIMAL64), null));
    }

    static List<Line> roundingBias() {
        return List.of(
                new Line("0.125 + 0.135 + 0.145 + 0.155", sum(UnaryOperator.identity()), null),
                new Line(
                        "sum of each amount.setScale(2, RoundingMode.HALF_UP)",
                        sum(a -> a.setScale(2, RoundingMode.HALF_UP)),
                        "0.56"),
                new Line(
                        "sum of each amount.setScale(2, RoundingMode.HALF_EVEN)",
                        sum(a -> a.setScale(2, RoundingMode.HALF_EVEN)),
                        "0.56"));
    }

    private static BigDecimal sum(UnaryOperator<BigDecimal> rounding) {
        return HALVES.stream().map(rounding).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
