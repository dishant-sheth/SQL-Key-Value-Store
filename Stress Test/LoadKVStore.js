import http from "k6/http";
import { check } from "k6";

const BASE_URL = "http://localhost:8080";
const PATH = "/kvstore";

// Concurrency ramp (tune as needed for your laptop)
export const options = {
  stages: [
    { duration: "10s", target: 20 },
    { duration: "15s", target: 50 },
    { duration: "20s", target: 100 },
    { duration: "20s", target: 150 }, // stress
    { duration: "20s", target: 150 }, // hold
    { duration: "10s", target: 0 },
  ],
  thresholds: {
    http_req_failed: ["rate<0.02"],
    http_req_duration: ["p(95)<300", "p(99)<800"],
  },
};

const PUT_PCT = parseInt(__ENV.PUT_PCT || "40"); // rest are GETs

// Key distribution (hot keys create contention)
const HOT_KEYSPACE = parseInt(__ENV.HOT_KEYSPACE || "200");
const COLD_KEYSPACE = parseInt(__ENV.COLD_KEYSPACE || "5000");
const HOT_PCT = parseInt(__ENV.HOT_PCT || "75");

// Value size
const VALUE_BYTES = parseInt(__ENV.VALUE_BYTES || "128");

// Short TTLs so your invalidator/cleanup can delete during test
// 70% of PUTs: ttl 2..10 sec, 30%: ttl 10..30 sec (still short)
const TTL_VERY_SHORT_PCT = parseInt(__ENV.TTL_VERY_SHORT_PCT || "70");
const TTL_VERY_SHORT_MIN = parseInt(__ENV.TTL_VERY_SHORT_MIN || "2");
const TTL_VERY_SHORT_MAX = parseInt(__ENV.TTL_VERY_SHORT_MAX || "10");
const TTL_SHORT_MIN = parseInt(__ENV.TTL_SHORT_MIN || "10");
const TTL_SHORT_MAX = parseInt(__ENV.TTL_SHORT_MAX || "30");

function rint(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

function randAlphaNum(n) {
  const chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  let s = "";
  for (let i = 0; i < n; i++) s += chars.charAt(rint(0, chars.length - 1));
  return s;
}

// Ensure first character is a-z (your sharding expects that)
function keyFor(i) {
  const prefix = "abcdefghijklmnopqrstuvwxyz".charAt(i % 26);
  return `${prefix}ey${i}`;
}

function chooseKey() {
  const useHot = rint(1, 100) <= HOT_PCT;
  const space = useHot ? HOT_KEYSPACE : COLD_KEYSPACE;
  return keyFor(rint(1, space));
}

function chooseOp() {
  return rint(1, 100) <= PUT_PCT ? "put" : "get";
}

function chooseTTL() {
  const veryShort = rint(1, 100) <= TTL_VERY_SHORT_PCT;
  return veryShort
    ? rint(TTL_VERY_SHORT_MIN, TTL_VERY_SHORT_MAX)
    : rint(TTL_SHORT_MIN, TTL_SHORT_MAX);
}

export default function () {
  const key = chooseKey();
  const op = chooseOp();

  if (op === "get") {
    const url = `${BASE_URL}${PATH}?key=${encodeURIComponent(key)}`;
    const res = http.get(url, {
      tags: { op: "get" },
      timeout: "10s",
    });

    // Your server might return 200 with empty string on miss, or 404.
    check(res, {
      "GET status ok": (r) => r.status === 200 || r.status === 422 || r.status === 400,
    });
    return;
  }

  // PUT
  const ttl = chooseTTL();
  const payload = JSON.stringify({
    key,
    value: randAlphaNum(VALUE_BYTES),
    ttl,
  });

  const res = http.put(`${BASE_URL}${PATH}`, payload, {
    headers: { "Content-Type": "application/json" },
    tags: { op: ttl <= TTL_VERY_SHORT_MAX ? "put_very_short_ttl" : "put_short_ttl" },
    timeout: "10s",
  });

  check(res, {
    "PUT status ok": (r) => r.status === 200 || r.status === 201 || r.status === 204,
  });
}
