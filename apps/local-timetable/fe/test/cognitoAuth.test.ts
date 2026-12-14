import { createHash } from "node:crypto";
import { afterEach, beforeEach, describe, it, mock } from "node:test";
import assert from "node:assert/strict";
import { createCognitoAuth, readCognitoConfigFromDocument } from "../src/cognitoAuth.js";

const CFG = {
  domain: "urt-lt.auth.eu-west-2.amazoncognito.com",
  clientId: "abc123",
  redirectUri: "https://app.example/",
  logoutUri: "https://app.example/",
};

function setPageUrl(pathAndQuery: string): void {
  (window as unknown as { happyDOM: { setURL(url: string): void } }).happyDOM.setURL(
    `https://app.example${pathAndQuery}`,
  );
}

describe("cognitoAuth sign-in and tokens", () => {
  const realFetch = globalThis.fetch;
  let assigned: string[];

  beforeEach(() => {
    sessionStorage.clear();
    assigned = [];
    mock.method(window.location, "assign", (url: string) => {
      assigned.push(url);
    });
  });

  afterEach(() => {
    mock.restoreAll();
    globalThis.fetch = realFetch;
    sessionStorage.clear();
  });

  function storeTokens(tokens: Record<string, unknown>): void {
    sessionStorage.setItem("urt-lt.cognito.tokens", JSON.stringify(tokens));
  }

  it("signIn sends a URL-safe PKCE challenge that matches the stored verifier", async () => {
    await createCognitoAuth(CFG).signIn();
    assert.equal(assigned.length, 1);
    const url = new URL(assigned[0]!);
    assert.equal(url.origin, `https://${CFG.domain}`);
    assert.equal(url.searchParams.get("code_challenge_method"), "S256");
    const challenge = url.searchParams.get("code_challenge")!;
    const state = url.searchParams.get("state")!;
    const verifier = sessionStorage.getItem("urt-lt.cognito.code_verifier")!;
    assert.match(challenge, /^[A-Za-z0-9_-]+$/);
    assert.match(verifier, /^[A-Za-z0-9_-]+$/);
    assert.match(state, /^[A-Za-z0-9_-]+$/);
    const expected = createHash("sha256").update(verifier).digest("base64url");
    assert.equal(challenge, expected);
  });

  it("isAuthenticated and getBearerToken follow the stored tokens", async () => {
    const auth = createCognitoAuth(CFG);
    assert.equal(auth.isAuthenticated(), false);
    assert.equal(await auth.getBearerToken(), null);
    storeTokens({ accessToken: "a", idToken: "id-1", expiresAt: Date.now() + 60_000 });
    assert.equal(auth.isAuthenticated(), true);
    assert.equal(await auth.getBearerToken(), "id-1");
  });

  it("getBearerToken refreshes an expired token and clears it when refresh fails", async () => {
    const auth = createCognitoAuth(CFG);
    storeTokens({ accessToken: "a", idToken: "old", refreshToken: "r", expiresAt: Date.now() - 1 });
    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ access_token: "a2", id_token: "id-2", expires_in: 3600 }), {
        status: 200,
      })) as typeof fetch;
    assert.equal(await auth.getBearerToken(), "id-2");

    storeTokens({ accessToken: "a", idToken: "old", refreshToken: "r", expiresAt: Date.now() - 1 });
    globalThis.fetch = (async () => new Response("no", { status: 400 })) as typeof fetch;
    assert.equal(await auth.getBearerToken(), null);
    assert.equal(auth.isAuthenticated(), false);

    storeTokens({ accessToken: "a", idToken: "old", expiresAt: Date.now() - 1 });
    assert.equal(await auth.getBearerToken(), null);
  });

  it("completeRedirectIfPresent rejects a state mismatch and an error parameter", async () => {
    const auth = createCognitoAuth(CFG);
    setPageUrl("/?code=c1&state=wrong");
    await assert.rejects(auth.completeRedirectIfPresent(), /state\/verifier mismatch/);
    setPageUrl("/?error=access_denied");
    await assert.rejects(auth.completeRedirectIfPresent(), /cognito: access_denied/);
    setPageUrl("/");
    assert.equal(await auth.completeRedirectIfPresent(), false);
  });

  it("completeRedirectIfPresent exchanges the code and stores the tokens", async () => {
    const auth = createCognitoAuth(CFG);
    await auth.signIn();
    const state = new URL(assigned[0]!).searchParams.get("state")!;
    setPageUrl(`/?code=c1&state=${state}`);
    globalThis.fetch = (async () =>
      new Response(
        JSON.stringify({ access_token: "a", id_token: "id-3", refresh_token: "r", expires_in: 3600 }),
        { status: 200 },
      )) as typeof fetch;
    assert.equal(await auth.completeRedirectIfPresent(), true);
    assert.equal(await auth.getBearerToken(), "id-3");
    assert.equal(window.location.search, "");
  });

  it("signOut clears tokens and goes to the logout URL", () => {
    const auth = createCognitoAuth(CFG);
    storeTokens({ accessToken: "a", idToken: "i", expiresAt: Date.now() + 60_000 });
    auth.signOut();
    assert.equal(auth.isAuthenticated(), false);
    assert.match(assigned[0]!, /\/logout\?client_id=abc123/);
  });
});

describe("cognitoAuth config", () => {
  it("returns null when cognito metas empty", () => {
    document.head.innerHTML = `
      <meta name="cognito-domain" content="" />
      <meta name="cognito-client-id" content="" />
    `;
    assert.equal(readCognitoConfigFromDocument(document), null);
  });

  it("reads domain and client id with default redirect from location", () => {
    document.head.innerHTML = `
      <meta name="cognito-domain" content="urt-lt.auth.eu-west-2.amazoncognito.com" />
      <meta name="cognito-client-id" content="abc123" />
    `;
    const cfg = readCognitoConfigFromDocument(document);
    assert.ok(cfg);
    assert.equal(cfg?.domain, "urt-lt.auth.eu-west-2.amazoncognito.com");
    assert.equal(cfg?.clientId, "abc123");
    assert.ok(cfg?.redirectUri.endsWith("/"));
  });

  it("uses explicit redirect/logout metas when set", () => {
    document.head.innerHTML = `
      <meta name="cognito-domain" content="urt-lt.auth.eu-west-2.amazoncognito.com" />
      <meta name="cognito-client-id" content="abc123" />
      <meta name="cognito-redirect-uri" content="https://d2swtj5trh3qgr.cloudfront.net" />
      <meta name="cognito-logout-uri" content="https://d2swtj5trh3qgr.cloudfront.net" />
    `;
    const cfg = readCognitoConfigFromDocument(document);
    assert.equal(cfg?.redirectUri, "https://d2swtj5trh3qgr.cloudfront.net/");
    assert.equal(cfg?.logoutUri, "https://d2swtj5trh3qgr.cloudfront.net/");
  });
});
