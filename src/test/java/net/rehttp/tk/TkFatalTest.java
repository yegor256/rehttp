/*
 * SPDX-FileCopyrightText: Copyright (c) 2017-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package net.rehttp.tk;

import java.net.HttpURLConnection;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.takes.facets.fallback.RqFallback;
import org.takes.rs.RsPrint;

/**
 * Test case for {@link TkFatal}.
 *
 * @since 1.0
 */
final class TkFatalTest {

    @Test
    void rendersExceptionInErrorPage() throws Exception {
        MatcherAssert.assertThat(
            "Fatal error page did not render the exception",
            new RsPrint(
                new TkFatal().route(
                    new RqFallback.Fake(
                        HttpURLConnection.HTTP_INTERNAL_ERROR,
                        new IllegalStateException("Échec du traitement")
                    )
                ).get()
            ).printBody(),
            Matchers.containsString("<pre>java.lang.IllegalStateException: Échec du traitement")
        );
    }
}
