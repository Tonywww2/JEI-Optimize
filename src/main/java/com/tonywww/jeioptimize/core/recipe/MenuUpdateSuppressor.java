package com.tonywww.jeioptimize.core.recipe;

/** Each scope doubles as its stack entry. Empty threads retain no menu or backing array. */
public final class MenuUpdateSuppressor {
    private static final ThreadLocal<Scope> SUPPRESSED = new ThreadLocal<>();

    private MenuUpdateSuppressor() {
    }

    public static Scope suppress(Object menu) {
        if (menu == null) {
            return Scope.EMPTY;
        }
        Scope scope = new Scope(menu, SUPPRESSED.get());
        SUPPRESSED.set(scope);
        return scope;
    }

    public static boolean isSuppressed(Object menu) {
        if (menu != null) {
            for (Scope scope = SUPPRESSED.get(); scope != null; scope = scope.previous) {
                if (scope.menu == menu) {
                    return true;
                }
            }
        }
        return false;
    }

    public static final class Scope implements AutoCloseable {
        private static final Scope EMPTY = new Scope(null, null);
        private Object menu;
        private Scope previous;

        private Scope(Object menu, Scope previous) {
            this.menu = menu;
            this.previous = previous;
        }

        @Override
        public void close() {
            if (menu == null) {
                return;
            }
            Scope current = SUPPRESSED.get();
            if (current == this) {
                SUPPRESSED.set(previous);
            } else {
                // Unlink this exact scope, even when the same menu was suppressed twice.
                while (current != null && current.previous != this) {
                    current = current.previous;
                }
                if (current == null) {
                    return;
                }
                current.previous = previous;
            }
            menu = null;
            previous = null;
        }
    }
}
