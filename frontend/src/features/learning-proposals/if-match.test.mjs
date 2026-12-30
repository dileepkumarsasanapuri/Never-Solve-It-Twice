import test from "node:test";
import assert from "node:assert/strict";
import { isValidIfMatchVersion } from "./if-match.ts";

test("accepts version 0 (previously rejected by [1-9] regex)", () => {
  const previousRegex = /^(?:"[1-9]\d*"|[1-9]\d*)$/;

  assert.equal(previousRegex.test('"0"'), false);
  assert.equal(previousRegex.test("0"), false);

  assert.equal(isValidIfMatchVersion('"0"'), true);
  assert.equal(isValidIfMatchVersion("0"), true);
});

test("accepts positive quoted and unquoted versions", () => {
  assert.equal(isValidIfMatchVersion('"1"'), true);
  assert.equal(isValidIfMatchVersion("42"), true);
});

test("rejects missing, weak, negative, and malformed If-Match values", () => {
  for (const invalid of [null, "", '"-1"', "-1", 'W/"1"', '"1', '1"', "abc", '"1.0"']) {
    assert.equal(isValidIfMatchVersion(invalid), false, `Expected reject for ${String(invalid)}`);
  }
});
