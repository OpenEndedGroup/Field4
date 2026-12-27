const { deepEqual } = require("node:assert/strict");
const { test } = require("node:test");
const { directoryFields, tailnetCandidates } = require("./field-discovery.cjs");

test("tailnet discovery uses online peer addresses and the Field and Serve ports", () => {
  const status = {
    BackendState: "Running",
    Self: { TailscaleIPs: ["100.64.1.1"] },
    Peer: {
      studio: { Online: true, HostName: "Studio", DNSName: "studio.example.ts.net.", TailscaleIPs: ["100.64.1.2"] },
      render: { Online: true, HostName: "Render", DNSName: "outside.example.org.", TailscaleIPs: ["fd7a:115c:a1e0::2"] },
      offline: { Online: false, TailscaleIPs: ["100.64.1.3"] },
      expired: { Online: true, Expired: true, TailscaleIPs: ["100.64.1.4"] },
      self: { Online: true, TailscaleIPs: ["100.64.1.1"] },
      outside: { Online: true, DNSName: "outside.example.ts.net.", TailscaleIPs: ["192.168.1.2", "100.128.1.2", "::1"] },
    },
  };
  deepEqual(tailnetCandidates(status), [
    { name: "Studio", ip: "100.64.1.2", port: 9092, url: "https://100.64.1.2:9092" },
    { name: "Studio", ip: "100.64.1.2", port: 443, dns: "studio.example.ts.net", url: "https://studio.example.ts.net" },
    { name: "Studio", ip: "100.64.1.2", port: 8443, dns: "studio.example.ts.net", url: "https://studio.example.ts.net:8443" },
    { name: "Render", ip: "fd7a:115c:a1e0::2", port: 9092, url: "https://[fd7a:115c:a1e0::2]:9092" },
  ]);
  deepEqual(tailnetCandidates({ ...status, BackendState: "Stopped" }), []);
});

test("a peer's directory names its Fields, and only the peer we asked is linked", () => {
  const peer = { name: "Studio", dns: "studio.example.ts.net" };
  const body = JSON.stringify({ machine: "elsewhere.example.ts.net", fields: [
    { port: 9092, tailnetPort: 29092, repoRoot: "/Users/x/field4", branch: "main" },
    { port: 9745, tailnetPort: 29745, repoRoot: "/w/moire", branch: "moire" },
    { tailnetPort: "9092@evil.example", repoRoot: "/x" },
    { port: 9093, tailnetPort: null, repoRoot: "/unpublished" },
  ] });
  deepEqual(directoryFields(peer, body), [
    { name: "Studio: field4 main", url: "https://studio.example.ts.net:29092", source: "Tailscale" },
    { name: "Studio: moire", url: "https://studio.example.ts.net:29745", source: "Tailscale" },
  ]);
  deepEqual(directoryFields(peer, "<html>"), []);
});
