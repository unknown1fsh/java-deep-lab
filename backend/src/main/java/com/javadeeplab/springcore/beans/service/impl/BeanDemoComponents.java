package com.javadeeplab.springcore.beans.service.impl;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Scope;

/**
 * The demo beans of the {@code bean-scopes} and {@code circular-dependency} experiments. The classes deliberately
 * carry no stereotype annotation and are never component-scanned: each experiment registers the ones it needs in its
 * own fresh child context, so none of them can enter the running application context.
 */
public final class BeanDemoComponents {

    private BeanDemoComponents() {}

    /** A default singleton bean. */
    public static class SingletonComponent {}

    /** A prototype bean: every lookup creates a new instance. */
    @Scope("prototype")
    public static class PrototypeComponent {}

    /** A singleton that receives one prototype instance injected directly when it is created. */
    public static class PrototypeHolder {

        private final PrototypeComponent prototype;

        public PrototypeHolder(PrototypeComponent prototype) {
            this.prototype = prototype;
        }

        public PrototypeComponent prototype() {
            return prototype;
        }
    }

    /** A singleton that asks an {@link ObjectProvider} for a fresh prototype on every call. */
    public static class ProviderHolder {

        private final ObjectProvider<PrototypeComponent> provider;

        public ProviderHolder(ObjectProvider<PrototypeComponent> provider) {
            this.provider = provider;
        }

        public PrototypeComponent nextPrototype() {
            return provider.getObject();
        }
    }

    /** Constructor-injects {@link CycleB}, forming a constructor cycle with it. */
    public static class CycleA {

        public CycleA(CycleB b) {}
    }

    /** Constructor-injects {@link CycleA}, forming a constructor cycle with it. */
    public static class CycleB {

        public CycleB(CycleA a) {}
    }

    /** Constructor-injects {@link LazyCycleB}, which delays the cycle through a lazy proxy. */
    public static class LazyCycleA {

        public LazyCycleA(LazyCycleB b) {}
    }

    /** Constructor-injects a {@code @Lazy} proxy of {@link LazyCycleA}, breaking the constructor cycle. */
    public static class LazyCycleB {

        public LazyCycleB(@Lazy LazyCycleA a) {}
    }
}
