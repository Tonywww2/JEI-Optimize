package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.platform.mixin.accessor.ElementSearchStorageAccessor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class TooltipDirectSearchStorageTest {
    public static void main(String[] arguments) {
        FakeStorage first = new FakeStorage();
        FakeStorage second = new FakeStorage();
        FakeSearch search = new FakeSearch();
        search.searchables.put("names", new FakeSearchable(first));
        search.searchables.put("disabled", new FakeSearchable(null));
        search.searchables.put("tags", new FakeSearchable(second));
        check(DirectSearchStorages.storagesOf(search).isEmpty(), "no speculative calls into a custom searchable");
        check(DirectSearchStorages.storagesOf(new Object()).isEmpty(), "a search without the accessor has no storages");
        DirectSearchStorages.flush(first);
        DirectSearchStorages.flush(new FailingStorage());
        check(first.tokens.isEmpty(), "unknown storage must not receive Lucene-only probes");
        System.out.println("TooltipDirectSearchStorageTest passed");
    }

    public static final class FakeSearch implements ElementSearchStorageAccessor {
        private final Map<Object, Object> searchables = new LinkedHashMap<>();

        @Override
        public Map<Object, Object> jeiopt$prefixedSearchables() {
            return searchables;
        }
    }

    public static final class FakeSearchable {
        private final Object storage;

        FakeSearchable(Object storage) {
            this.storage = storage;
        }

        public Object getSearchStorage() {
            throw new AssertionError("Unexpected query of " + storage);
        }
    }

    public static final class FakeStorage {
        private final List<String> tokens = new ArrayList<>();

        public void getSearchResults(String token, Consumer<Object> resultsConsumer) {
            tokens.add(token);
        }
    }

    public static final class FailingStorage {
        public void getSearchResults(String token, Consumer<Object> resultsConsumer) {
            throw new UnsupportedOperationException("test");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
