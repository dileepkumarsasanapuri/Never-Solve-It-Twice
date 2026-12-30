import test from "node:test";
import assert from "node:assert/strict";
import { isPageResponse, parseNonNegativeInt } from "./pagination.ts";

test("parseNonNegativeInt accepts missing values using fallback", () => {
  assert.equal(parseNonNegativeInt(null, 0), 0);
  assert.equal(parseNonNegativeInt(undefined, 10), 10);
  assert.equal(parseNonNegativeInt("", 10), 10);
});

test("parseNonNegativeInt parses valid non-negative integers", () => {
  assert.equal(parseNonNegativeInt("0", 10), 0);
  assert.equal(parseNonNegativeInt("25", 10), 25);
});

test("parseNonNegativeInt rejects negative, decimal, and non-numeric values", () => {
  assert.equal(parseNonNegativeInt("-1", 0), null);
  assert.equal(parseNonNegativeInt("1.5", 0), null);
  assert.equal(parseNonNegativeInt("abc", 0), null);
});

test("isPageResponse validates Spring Data Page shape", () => {
  const isString = (item) => typeof item === "string";

  assert.equal(
    isPageResponse(
      {
        content: ["a", "b"],
        totalElements: 2,
        totalPages: 1,
        number: 0,
        size: 10,
        first: true,
        last: true,
        empty: false,
        numberOfElements: 2,
      },
      isString,
    ),
    true,
  );

  assert.equal(isPageResponse(["a", "b"], isString), false);
  assert.equal(
    isPageResponse(
      {
        content: [123],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 10,
        first: true,
        last: true,
        empty: false,
        numberOfElements: 1,
      },
      isString,
    ),
    false,
  );
});
