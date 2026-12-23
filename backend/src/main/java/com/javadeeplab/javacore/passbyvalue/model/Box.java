package com.javadeeplab.javacore.passbyvalue.model;

/** A mutable object the experiments pass around: callers and methods share it through references. */
public final class Box {

    private String label;

    public Box(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return "Box[" + label + "]";
    }
}
