package com.tonywww.jeioptimize.core.index.client;

import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.IElementSearch;

/** The client-thread insertion shared by the budgeted builder and optional tooltip observer. */
@FunctionalInterface
public interface ElementAppender {
    void add(IElementSearch search, IListElementInfo<?> element);
}
