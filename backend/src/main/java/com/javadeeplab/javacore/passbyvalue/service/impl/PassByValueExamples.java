package com.javadeeplab.javacore.passbyvalue.service.impl;

import java.util.LinkedHashMap;
import java.util.Map;

import com.javadeeplab.javacore.passbyvalue.model.Box;

/**
 * The code the pass-by-value lab runs. Each method receives copies of the caller's references; the {@code probe}
 * lines only photograph memory and change nothing.
 */
final class PassByValueExamples {

    private PassByValueExamples() {}

    /** BREAK: swaps the method's own copies of the references; the caller's variables do not move. */
    static void swap(Box x, Box y, MemoryProbe probe) {
        probe.enter("swap(x, y)", "jc01.swap.enter", vars("x", x, "y", y));
        Box tmp = x;
        x = y;
        y = tmp;
        probe.exit("swap(x, y)", "jc01.swap.exit", vars("x", x, "y", y, "tmp", tmp));
    }

    /** UNDERSTAND: follows the copied reference and changes the shared object; the caller sees it. */
    static void rename(Box box, String label, MemoryProbe probe) {
        probe.enter("rename(box)", "jc01.rename.enter", vars("box", box));
        box.setLabel(label);
        probe.exit("rename(box)", "jc01.rename.exit", vars("box", box));
    }

    /** UNDERSTAND: points the method's copy at a new object; the caller still points at the old one. */
    static void replace(Box box, String label, MemoryProbe probe) {
        probe.enter("replace(box)", "jc01.replace.enter", vars("box", box));
        box = new Box(label);
        probe.exit("replace(box)", "jc01.replace.exit", vars("box", box));
    }

    /** FIX: returns the references in the new order; only the caller can assign its own variables. */
    static Box[] swapped(Box x, Box y, MemoryProbe probe) {
        probe.enter("swapped(x, y)", "jc01.swapped.enter", vars("x", x, "y", y));
        Box[] result = {y, x};
        probe.exit("swapped(x, y)", "jc01.swapped.exit", vars("x", x, "y", y));
        return result;
    }

    private static Map<String, Box> vars(Object... namesAndValues) {
        Map<String, Box> vars = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            vars.put((String) namesAndValues[i], (Box) namesAndValues[i + 1]);
        }
        return vars;
    }
}
