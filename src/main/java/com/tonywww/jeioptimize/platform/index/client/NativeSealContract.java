package com.tonywww.jeioptimize.platform.index.client;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Audit of the JEI 29.43.0.106 builder and its complete build-time dependency chain.
 * The frozen builder reads only strings, positional arrays and reference identity.
 * A changed implementation must stay on the client until its build method is reviewed. */
final class NativeSealContract {
    private static final String ROOT = "/mezz/jei/";
    private static final String TREE = "modshade/net/mezzdev/suffixtree/";
    private static final String BAKED = "modshade/net/mezzdev/bakedsubstring/BakedSubstringIndex";
    private static final String[] CLASSES = {
        "common/search/BakedSubstringIndexBuilder", "common/search/BakedSubstringIndexSearchStorage",
        "common/search/GeneralizedSuffixTreeSearchStorage", BAKED + "$Builder",
        BAKED + "$CandidateResultCollection$1", BAKED + "$CandidateResultCollection", BAKED,
        TREE + "FieldsAndMethodsAreNonnullByDefault", TREE + "GeneralizedSuffixTree", TREE + "ISuffixTree",
        TREE + "Node", TREE + "Pair", TREE + "RootNode", TREE + "SubString"
    };
    private static final String AUDITED = "c558587bb539bf157bdd7cd33339160314f51b9a33d720d946c3fd2bf235ad0b";

    private NativeSealContract() {}

    static boolean supports(Class<?> type) {
        return type.getName().equals("mezz.jei.common.search.BakedSubstringIndexBuilder") && VERIFIED.get(type);
    }

    private static final ClassValue<Boolean> VERIFIED = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                // Do not accept a wrapper or a builder with injected callbacks.
                if (type.getDeclaredFields().length != 1 || type.getDeclaredMethods().length != 2) return false;
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[8192];
                for (String name : CLASSES) {
                    try (var in = type.getResourceAsStream(ROOT + name + ".class")) {
                        if (in == null) return false;
                        int total = 0;
                        for (int n; (n = in.read(buffer)) != -1;) {
                            if (n == 0 || (total += n) > 128 * 1024) return false;
                            digest.update(buffer, 0, n);
                        }
                    }
                }
                return AUDITED.equals(HexFormat.of().formatHex(digest.digest()));
            } catch (IOException | NoSuchAlgorithmException | RuntimeException | LinkageError unavailable) {
                return false;
            }
        }
    };
}
