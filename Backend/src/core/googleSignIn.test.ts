import { afterEach, describe, expect, it } from "vitest";
import { ENV } from "./env.js";
import { googleAndroidServerClientId } from "./googleSignIn.js";

const before = { web: ENV.googleSigninWebClientId, android: ENV.googleSigninAndroidClientId };

afterEach(() => {
  ENV.googleSigninWebClientId = before.web;
  ENV.googleSigninAndroidClientId = before.android;
});

describe("what the Android app hands Google", () => {
  it("is the web client's id, once an Android client exists", () => {
    ENV.googleSigninWebClientId = "web-1.apps.googleusercontent.com";
    ENV.googleSigninAndroidClientId = "android-1.apps.googleusercontent.com";
    expect(googleAndroidServerClientId()).toBe("web-1.apps.googleusercontent.com");
  });

  it("is nothing with no Android client, so Android draws no Google button", () => {
    ENV.googleSigninWebClientId = "web-1.apps.googleusercontent.com";
    ENV.googleSigninAndroidClientId = "";
    expect(googleAndroidServerClientId()).toBeNull();
  });

  it("is nothing with no web client, whose id the token must name", () => {
    ENV.googleSigninWebClientId = "";
    ENV.googleSigninAndroidClientId = "android-1.apps.googleusercontent.com";
    expect(googleAndroidServerClientId()).toBeNull();
  });
});
