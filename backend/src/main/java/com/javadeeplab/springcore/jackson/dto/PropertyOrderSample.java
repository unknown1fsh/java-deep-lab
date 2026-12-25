package com.javadeeplab.springcore.jackson.dto;

/**
 * A bean whose fields are declared in non-alphabetical order (zebra, apple, mango). Records and classes with a
 * property-based creator keep declaration order regardless of SORT_PROPERTIES_ALPHABETICALLY, so this experiment uses
 * a simple bean with public fields and the implicit no-arg constructor.
 */
public class PropertyOrderSample {

    public String zebra = "z";
    public String apple = "a";
    public String mango = "m";
}
