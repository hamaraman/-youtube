package com.example.demo.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 외부에서 주입 가능한 URL(embedUrl, thumbnailUrl 등)의 보안 검증.
 *
 * 배경:
 *  - 이전에는 embedUrl/thumbnailUrl을 trim()만 한 채 DB에 저장하고 프론트에서
 *    <iframe src="${escapeHtml(url)}"> 로 렌더링했다.
 *  - escapeHtml은 속성 컨텍스트의 URL 공격을 막지 못한다
 *    (javascript:, data:, 내부망 IP 노출, 트래커 도메인 등).
 *  - 따라서 "저장 시점"에 백엔드에서 화이트리스트/프로토콜/내부망 차단을 강제한다.
 *
 * 설계:
 *  - embedUrl: YouTube embed 만 허용 (사용자가 YouTube URL만 넣을 수 있게).
 *  - thumbnailUrl: http/https 만 허용 + 내부망/루프백/링크로컬 차단.
 *  - trusted-proxy 알림: IP 검증은 {@link LoginAttemptService} 에서 처리.
 *  - 모든 검증은 실패 시 빈 문자열이 아니라 "거부" 의미의 null 을 반환하며,
 *    호출부에서 거부 여부로 판단한다(placeholder URL을 쓰는 것과 거부를 구분).
 */
@Component
public class UrlValidator {

    /** YouTube embed 화이트리스트 호스트(소문자, 포트/경로 무관). */
    private static final Set<String> YOUTUBE_EMBED_HOSTS = Set.of(
            "www.youtube.com",
            "youtube.com",
            "m.youtube.com",
            "youtu.be",
            "www.youtube-nocookie.com",
            "youtube-nocookie.com"
    );

    /** YouTube embed 경로 패턴: /embed/VIDEO_ID, /shorts/VIDEO_ID, /live/VIDEO_ID, youtu.be/VIDEO_ID. */
    private static final Pattern YOUTUBE_EMBED_PATH = Pattern.compile(
            "^/(embed|shorts|live)/[A-Za-z0-9_-]{6,}$"
    );
    private static final Pattern YOUTU_BE_PATH = Pattern.compile(
            "^/[A-Za-z0-9_-]{6,}$"
    );

    private final boolean blockPrivateNetworkTargets;

    public UrlValidator(@Value("${url-validator.block-private-network:true}") boolean blockPrivateNetworkTargets) {
        this.blockPrivateNetworkTargets = blockPrivateNetworkTargets;
    }

    /**
     * embed URL 검증. 허용되는 형식의 정규화된 embed URL을 반환하고,
     * 허용되지 않으면 null 을 반환한다.
     *
     * 허용 예:
     *   https://www.youtube.com/embed/dQw4w9WgXcQ
     *   https://youtu.be/dQw4w9WgXcQ
     *   https://www.youtube.com/shorts/dQw4w9WgXcQ
     *   https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ
     *
     * 거부 예:
     *   javascript:alert(1)
     *   data:text/html,<script>...</script>
     *   https://example.com/embed/x          (YouTube 아님)
     *   https://www.youtube.com//watch?v=... (embed 경로 아님 — watch URL은 embed 변환 별도 필요)
     */
    public String sanitizeEmbedUrl(String raw) {
        if (raw == null) return null;
        String url = raw.trim();
        if (url.isEmpty()) return null;

        URI uri;
        try {
            // java.net.URI 는 javascript:/data: 도 scheme으로 파싱한다.
            uri = new URI(url);
        } catch (URISyntaxException e) {
            return null;
        }

        String scheme = uri.getScheme();
        if (scheme == null) return null;
        scheme = scheme.toLowerCase();
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            // javascript:, data:, file:, blob: 등 전부 거부
            return null;
        }

        String host = uri.getHost();
        if (host == null) return null;
        host = host.toLowerCase();

        if (!YOUTUBE_EMBED_HOSTS.contains(host)) return null;

        String path = uri.getPath();
        if (path == null) return null;

        boolean ok;
        if ("youtu.be".equals(host)) {
            ok = YOUTU_BE_PATH.matcher(path).matches();
        } else {
            ok = YOUTUBE_EMBED_PATH.matcher(path).matches();
        }
        if (!ok) return null;

        // 정규화: host/path 만 살리고 쿼리/프래그먼트는 보존하되 위험 파라미터는 떼지 않는다
        // (YouTube embed 의 start/autoplay 등은 안전하다 판단). scheme 은 https 로 정규화.
        String httpsScheme = "https";
        StringBuilder normalized = new StringBuilder(httpsScheme).append("://").append(host).append(path);
        if (uri.getRawQuery() != null) normalized.append('?').append(uri.getRawQuery());
        return normalized.toString();
    }

    /**
     * thumbnail URL 검증. http/https 만 허용하고 (선택 시) 내부망 호스트를 차단한다.
     * 허용되면 trim 한 URL 을 반환, 거부면 null.
     *
     * 거부 예:
     *   javascript:...
     *   file:///...
     *   http://127.0.0.1:9000/...
     *   http://10.0.0.5/...
     *   http://localhost/...
     */
    public String sanitizeImageUrl(String raw) {
        if (raw == null) return null;
        String url = raw.trim();
        if (url.isEmpty()) return null;

        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            return null;
        }

        String scheme = uri.getScheme();
        if (scheme == null) return null;
        scheme = scheme.toLowerCase();
        if (!"https".equals(scheme) && !"http".equals(scheme)) return null;

        String host = uri.getHost();
        if (host == null) return null;

        if (blockPrivateNetworkTargets && isPrivateOrLoopback(host)) {
            return null;
        }

        return url;
    }

    /**
     * host 가 루프백/링크로컬/사설망/멀티캐스트 등 내부 주소인지 판별.
     * 호스트명이 IP 가 아니면 DNS 조회 후 판별(서버 요청당 1회).
     * 조회 실패 시(알 수 없는 호스트)는 거부하지 않는다 — 외부 도메인일 수 있으므로.
     * 단 "localhost" 문자열은 즉시 차단.
     */
    private boolean isPrivateOrLoopback(String host) {
        String h = host.toLowerCase();
        if ("localhost".equals(h) || h.endsWith(".localhost")) return true;

        try {
            InetAddress addr = InetAddress.getByName(host);
            return addr.isLoopbackAddress()
                    || addr.isAnyLocalAddress()
                    || addr.isLinkLocalAddress()
                    || addr.isSiteLocalAddress()  // 10/8, 172.16/12, 192.168/16
                    || addr.isMulticastAddress();
        } catch (UnknownHostException e) {
            // 도메인을 IP로 못 바꿈 — 외부 도메인일 가능성이 높으니 통과(내부망이면 DNS에서 막힘).
            // 하지만 "localhost" 같은 건 위에서 이미 차단했다.
            return false;
        }
    }
}
