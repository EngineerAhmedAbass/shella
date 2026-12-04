package com.shella.alwan;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rooms on the same Wi-Fi: the phone that makes the room runs LanServer and announces it with Android's
 * network service discovery (mDNS); other phones look for it and get its address. The service name is
 * "<room code> <owner name>". Found rooms go to the page as window.shellaLan([{code,name,host,port}]).
 */
final class Lan {
    private static final String TYPE = "_shella._tcp.";
    private final Context ctx;
    private final WebView web;
    private final NsdManager nsd;
    private NsdManager.RegistrationListener registration;
    private NsdManager.DiscoveryListener discovery;
    private final Map<String, JSONObject> found = new LinkedHashMap<String, JSONObject>();
    private final List<NsdServiceInfo> toResolve = new ArrayList<NsdServiceInfo>();
    private boolean resolving;

    Lan(Context ctx, WebView web) {
        this.ctx = ctx.getApplicationContext();
        this.web = web;
        this.nsd = (NsdManager) ctx.getSystemService(Context.NSD_SERVICE);
    }

    /** Starts the relay and announces the room. Returns {"ip":..., "port":...}, or {"error":...}. */
    synchronized String host(String code, String owner) {
        unhost();
        int port = LanServer.start();
        JSONObject r = new JSONObject();
        try {
            if (port < 0) return r.put("error", "port").toString();
            String ip = wifiAddress();
            r.put("ip", ip == null ? "" : ip).put("port", port);
            if (nsd != null) {
                NsdServiceInfo info = new NsdServiceInfo();
                String name = code + " " + owner;
                info.setServiceName(name.length() > 40 ? name.substring(0, 40) : name);
                info.setServiceType(TYPE);
                info.setPort(port);
                registration = new NsdManager.RegistrationListener() {
                    public void onServiceRegistered(NsdServiceInfo s) {
                    }

                    public void onRegistrationFailed(NsdServiceInfo s, int e) {
                    }

                    public void onServiceUnregistered(NsdServiceInfo s) {
                    }

                    public void onUnregistrationFailed(NsdServiceInfo s, int e) {
                    }
                };
                try {
                    nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration);
                } catch (Exception e) {
                    registration = null;
                }
            }
        } catch (Exception ignored) {
        }
        return r.toString();
    }

    synchronized void unhost() {
        if (registration != null && nsd != null) {
            try {
                nsd.unregisterService(registration);
            } catch (Exception ignored) {
            }
        }
        registration = null;
        LanServer.stop();
    }

    synchronized void discover(boolean on) {
        if (nsd == null) return;
        if (!on) {
            if (discovery != null) {
                try {
                    nsd.stopServiceDiscovery(discovery);
                } catch (Exception ignored) {
                }
            }
            discovery = null;
            found.clear();
            toResolve.clear();
            return;
        }
        if (discovery != null) {
            push();
            return;
        }
        discovery = new NsdManager.DiscoveryListener() {
            public void onDiscoveryStarted(String t) {
            }

            public void onDiscoveryStopped(String t) {
            }

            public void onStartDiscoveryFailed(String t, int e) {
                synchronized (Lan.this) {
                    discovery = null;
                }
            }

            public void onStopDiscoveryFailed(String t, int e) {
            }

            public void onServiceFound(NsdServiceInfo s) {
                synchronized (Lan.this) {
                    toResolve.add(s);
                    resolveNext();
                }
            }

            public void onServiceLost(NsdServiceInfo s) {
                synchronized (Lan.this) {
                    found.remove(s.getServiceName());
                    push();
                }
            }
        };
        try {
            nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discovery);
        } catch (Exception e) {
            discovery = null;
        }
    }

    /** Older Android resolves one service at a time, so they queue up here. */
    private void resolveNext() {
        if (resolving || toResolve.isEmpty() || discovery == null) return;
        resolving = true;
        NsdServiceInfo s = toResolve.remove(0);
        try {
            nsd.resolveService(s, new NsdManager.ResolveListener() {
                public void onResolveFailed(NsdServiceInfo i, int e) {
                    synchronized (Lan.this) {
                        resolving = false;
                        resolveNext();
                    }
                }

                public void onServiceResolved(NsdServiceInfo i) {
                    synchronized (Lan.this) {
                        resolving = false;
                        InetAddress a = i.getHost();
                        String name = i.getServiceName();
                        int sp = name.indexOf(' ');
                        if (a instanceof Inet4Address && sp > 0 && discovery != null) {
                            try {
                                found.put(name, new JSONObject().put("code", name.substring(0, sp)).put("name", name.substring(sp + 1))
                                        .put("host", a.getHostAddress()).put("port", i.getPort()));
                            } catch (Exception ignored) {
                            }
                            push();
                        }
                        resolveNext();
                    }
                }
            });
        } catch (Exception e) {
            resolving = false;
        }
    }

    private void push() {
        final String json = new JSONArray(new ArrayList<JSONObject>(found.values())).toString();
        web.post(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript("window.shellaLan&&window.shellaLan(" + json + ")", null);
            }
        });
    }

    /** This phone's address on the Wi-Fi (or its own hotspot), for typing in by hand. */
    static String wifiAddress() {
        String fallback = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String nm = n.getName();
                    if (nm.startsWith("wlan") || nm.startsWith("ap") || nm.startsWith("swlan") || nm.startsWith("eth")) return a.getHostAddress();
                    if (fallback == null) fallback = a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }
}
