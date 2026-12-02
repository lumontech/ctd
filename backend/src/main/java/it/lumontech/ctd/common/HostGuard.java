package it.lumontech.ctd.common;

import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;

/**
 * Impedisce che URL o server inseriti dagli utenti (canali API, server email personalizzati)
 * puntino alla rete interna del server (SSRF). Disattivabile con {@code app.channels.allow-private-hosts}.
 */
@Component
public class HostGuard {

    private final boolean allowPrivate;

    public HostGuard(AppProperties props) {
        this.allowPrivate = props.channels().allowPrivateHosts();
    }

    public void checkUrl(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception e) {
            throw new BusinessException("URL non valido");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))) {
            throw new BusinessException("Sono ammessi solo URL http/https");
        }
        checkHost(uri.getHost());
    }

    public void checkHost(String host) {
        if (host == null || host.isBlank()) throw new BusinessException("Host mancante");
        if (allowPrivate) return;
        try {
            for (InetAddress a : InetAddress.getAllByName(host)) {
                if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                        || a.isAnyLocalAddress() || a.isMulticastAddress() || isUniqueLocalV6(a) || isCgnat(a)) {
                    throw new BusinessException("Host non consentito: " + host + " punta a una rete privata");
                }
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Host non risolvibile: " + host);
        }
    }

    private static boolean isUniqueLocalV6(InetAddress a) {
        byte[] b = a.getAddress();
        return b.length == 16 && (b[0] & 0xfe) == 0xfc;
    }

    private static boolean isCgnat(InetAddress a) {
        byte[] b = a.getAddress();
        return b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64;
    }
}
