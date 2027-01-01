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
import java.util.concurrent.atomic.AtomicReference;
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

    /**
     * Retry row in the rendered details.
     */
    private static final String RETRY = ".//*[local-name()='p'][starts-with(.,'Next attempt on:')]";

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
        MatcherAssert.assertThat(
            "Successful delivery must render its HTTP code without another attempt",
            XhtmlMatchers.xhtml(TkAppITCase.details(HttpURLConnection.HTTP_OK)),
            XhtmlMatchers.hasXPaths(
                TkAppITCase.status(HttpURLConnection.HTTP_OK),
                String.format("/*[local-name()='html'][not(%s)]", TkAppITCase.RETRY)
            )
        );
    }

    @Test
    void hidesRetryForTerminalDelivery() throws Exception {
        MatcherAssert.assertThat(
            "Terminal delivery must render its HTTP code without another attempt",
            XhtmlMatchers.xhtml(TkAppITCase.details(HttpURLConnection.HTTP_NOT_FOUND)),
            XhtmlMatchers.hasXPaths(
                TkAppITCase.status(HttpURLConnection.HTTP_NOT_FOUND),
                String.format("/*[local-name()='html'][not(%s)]", TkAppITCase.RETRY)
            )
        );
    }

    @Test
    void showsRetryForFailedDelivery() throws Exception {
        MatcherAssert.assertThat(
            "Failed delivery must render its HTTP code and next attempt",
            XhtmlMatchers.xhtml(TkAppITCase.details(HttpURLConnection.HTTP_INTERNAL_ERROR)),
            XhtmlMatchers.hasXPaths(
                TkAppITCase.status(HttpURLConnection.HTTP_INTERNAL_ERROR),
                String.format("/*[local-name()='html'][%s]", TkAppITCase.RETRY)
            )
        );
    }

    private static String details(final int code) throws Exception {
        final AtomicReference<String> report = new AtomicReference<>();
        new FtRemote((Take) req -> new RsWithStatus(code)).exec(
            home -> {
                final Base base = new DyBase(new Dynamo());
                final URL url = home.toURL();
                final long time = System.currentTimeMillis();
                base.target(url, time).act(new RqFake("GET", "/"));
                report.set(
                    new RsPrint(
                        new TkApp(base).act(TkAppITCase.request(url, time))
                    ).printBody()
                );
            }
        );
        return report.get();
    }

    private static String status(final int code) {
        return String.format(
            String.join(
                "",
                "//*[local-name()='p'][starts-with(.,'Recent HTTP code:')",
                " and *[local-name()='code']='%d']"
            ),
            code
        );
    }

    private static RqFake request(final URL url, final long time) {
        return new RqFake(
            new ListOf<>(
                String.format(
                    "GET /d?u=%s&t=%d",
                    URLEncoder.encode(url.toString(), StandardCharsets.UTF_8),
                    time
                ),
                "Host: www.rehttp.net", "Accept: text/html"
            ),
            ""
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
