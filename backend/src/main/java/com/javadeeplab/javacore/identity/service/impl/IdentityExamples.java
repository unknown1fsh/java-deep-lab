package com.javadeeplab.javacore.identity.service.impl;

/**
 * The code each experiment runs, written the way it would be in an application. The source panel shows this class,
 * so keep every expression exactly as the lab names it.
 */
final class IdentityExamples {

    private IdentityExamples() {}

    /** Both sides of one comparison. */
    record Pair(Object left, Object right) {}

    static Pair twoLiterals() {
        String left = "java";
        String right = "java";
        return new Pair(left, right);
    }

    static Pair newString() {
        String left = new String("java");
        String right = "java";
        return new Pair(left, right);
    }

    static Pair intern() {
        String left = new String("java").intern();
        String right = "java";
        return new Pair(left, right);
    }

    static Pair compileTimeConcat() {
        // Two constants: javac folds them into the literal "java" in the class file.
        String left = "ja" + "va";
        String right = "java";
        return new Pair(left, right);
    }

    /** {@code prefix} is a parameter, not a constant, so the concatenation runs at run time. */
    static Pair runtimeConcat(String prefix) {
        String left = prefix + "va";
        String right = "java";
        return new Pair(left, right);
    }

    static Pair integer127() {
        Integer left = 127; // Integer.valueOf(127)
        Integer right = 127;
        return new Pair(left, right);
    }

    static Pair integer128() {
        Integer left = 128; // Integer.valueOf(128)
        Integer right = 128;
        return new Pair(left, right);
    }
}
