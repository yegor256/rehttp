/*
 * SPDX-FileCopyrightText: Copyright (c) 2017-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package net.rehttp.tk;

import com.jcabi.matchers.XhtmlMatchers;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import net.rehttp.Dynamo;
import net.rehttp.Retry;
import net.rehttp.base.Base;
import net.rehttp.base.DyBase;
import org.cactoos.list.ListOf;
import org.cactoos.proc.RunnableOf;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.takes.Response;
import org.takes.Take;
import org.takes.http.FtRemote;
import org.takes.rq.RqFake;
import org.takes.rs.RsPrint;
import org.takes.rs.RsText;
import org.takes.rs.RsWithStatus;

/**
 * Integration case for {@link TkApp}.
 *
 * @since 1.0
 */
final class TkAppITCase {

    @BeforeEach
    void resourcesAvailable() {
        Assumptions.assumeFalse(
            TkAppTest.class.getResourceAsStream("/xsl/index.xsl") == null
        );
    }

    @Test
    void passesRequestThrough() throws Exception {
        final AtomicInteger count = new AtomicInteger(3);
        new FtRemote(
            (Take) req -> {
                final Response response;
                if (count.decrementAndGet() > 0) {
                    response = new RsWithStatus(
                        HttpURLConnection.HTTP_INTERNAL_ERROR
                    );
                } else {
                    response = new RsText("Success");
                }
                return response;
            }
        ).exec(TkAppITCase::check);
        MatcherAssert.assertThat(count.get(), Matchers.equalTo(0));
    }

    @Test
    void hidesRetryForSuccessfulDelivery() throws Exception {
        TkAppITCase.details(HttpURLConnection.HTTP_OK, false);
    }

    @Test
    void showsRetryForFailedDelivery() throws Exception {
        TkAppITCase.details(HttpURLConnection.HTTP_INTERNAL_ERROR, true);
    }

    private static void details(final int code, final boolean retry)
        throws Exception {
        new FtRemote((Take) req -> new RsWithStatus(code)).exec(
            home -> {
                final Base base = new DyBase(new Dynamo());
                final URL url = home.toURL();
                final long time = System.currentTimeMillis();
                base.target(url, time).act(new RqFake("GET", "/"));
                final String path = String.format(
                    "/d?u=%s&t=%d",
                    URLEncoder.encode(url.toString(), StandardCharsets.UTF_8),
                    time
                );
                MatcherAssert.assertThat(
                    new RsPrint(
                        new TkApp(base).act(new RqFake("GET", path))
                    ).printBody(),
                    retry
                        ? Matchers.containsString("Next attempt on:")
                        : Matchers.not(Matchers.containsString("Next attempt on:"))
                );
            }
        );
    }

    private static void check(final URI home) throws Exception {
        final Base base = new DyBase(new Dynamo(), 0L);
        MatcherAssert.assertThat(
            new RsPrint(
                new TkApp(base).act(
                    new RqFake(
                        new ListOf<String>(
                            String.format(
                                "PUT /%s",
                                URLEncoder.encode(
                                    home.toString(), StandardCharsets.UTF_8
                                )
                            ),
                            "Host: p.rehttp.net"
                        ),
                        ""
                    )
                )
            ).print(),
            Matchers.startsWith("HTTP/1.1 500")
        );
        final Runnable retry = new RunnableOf(new Retry(base));
        for (int idx = 0; idx < 10; ++idx) {
            retry.run();
        }
        MatcherAssert.assertThat(
            XhtmlMatchers.xhtml(
                new RsPrint(
                    new TkApp(base).act(
                        new RqFake(
                            new ListOf<>(
                                String.format(
                                    "GET /i?u=%s",
                                    URLEncoder.encode(
                                        home.toString(), StandardCharsets.UTF_8
                                    )
                                ),
                                "Host: www.rehttp.net",
                                "Accept: application/xml"
                            ),
                            ""
                        )
                    )
                ).printBody()
            ),
            XhtmlMatchers.hasXPaths(
                "/page/targets[not(target)]",
                "/page/history/target[code='200']",
                "/page/history/target[attempts='3']"
            )
        );
    }
}
