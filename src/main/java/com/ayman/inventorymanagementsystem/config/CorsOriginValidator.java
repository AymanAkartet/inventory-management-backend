package com.ayman.inventorymanagementsystem.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class CorsOriginValidator {

    private static final String PROPERTY_NAME = "APP_CORS_ALLOWED_ORIGINS";

    private CorsOriginValidator() {
    }

    public static List<String> parseAndValidate(String rawOrigins) {
        if (rawOrigins == null || rawOrigins.isBlank()) {
            throw new IllegalArgumentException(
                    PROPERTY_NAME + " must contain at least one valid origin");
        }

        String[] entries = rawOrigins.split(",", -1);
        Set<String> canonicalOrigins = new LinkedHashSet<>();

        for (String entry : entries) {
            String trimmedEntry = entry.strip();
            if (trimmedEntry.isEmpty()) {
                throw new IllegalArgumentException(
                        PROPERTY_NAME + " must not contain empty origin entries");
            }
            canonicalOrigins.add(canonicalize(trimmedEntry));
        }

        return List.copyOf(new ArrayList<>(canonicalOrigins));
    }

    private static String canonicalize(String origin) {
        if (origin.indexOf('*') >= 0) {
            throw invalid("must not contain wildcard origins");
        }

        URI uri;
        try {
            uri = new URI(origin);
        } catch (URISyntaxException ex) {
            throw invalid("contains a malformed origin");
        }

        if (!uri.isAbsolute() || uri.isOpaque()) {
            throw invalid("must contain only absolute hierarchical origins");
        }

        String scheme = uri.getScheme();
        if (scheme == null) {
            throw invalid("contains an origin without a scheme");
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw invalid("supports only http and https origins");
        }

        if (uri.getRawUserInfo() != null) {
            throw invalid("must not contain user information");
        }

        String rawPath = uri.getRawPath();
        if (rawPath != null && !rawPath.isEmpty()) {
            throw invalid("must not contain paths or trailing slashes");
        }

        if (uri.getRawQuery() != null) {
            throw invalid("must not contain queries");
        }

        if (uri.getRawFragment() != null) {
            throw invalid("must not contain fragments");
        }

        String host = uri.getHost();
        String rawAuthority = uri.getRawAuthority();
        if (host == null || host.isBlank()
                || rawAuthority == null || rawAuthority.isBlank()
                || rawAuthority.endsWith(":")) {
            throw invalid("must contain a valid host");
        }

        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw invalid("contains an invalid port");
        }

        String canonicalHost = host.toLowerCase(Locale.ROOT);
        if (canonicalHost.indexOf(':') >= 0
                && !(canonicalHost.startsWith("[") && canonicalHost.endsWith("]"))) {
            canonicalHost = "[" + canonicalHost + "]";
        }

        StringBuilder canonical = new StringBuilder();
        canonical.append(scheme).append("://").append(canonicalHost);
        if (port != -1 && !isDefaultPort(scheme, port)) {
            canonical.append(':').append(port);
        }
        return canonical.toString();
    }

    private static boolean isDefaultPort(String scheme, int port) {
        return ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
    }

    private static IllegalArgumentException invalid(String detail) {
        return new IllegalArgumentException(PROPERTY_NAME + " " + detail);
    }
}
