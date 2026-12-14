import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { kafkaJsConsumerConfig, readKafkaSettings } from "../../src/kafkaSettings.js";

const FULL_ENV = {
  KAFKA_BOOTSTRAP_SERVERS: " broker-a:9092 , broker-b:9092 ",
  KAFKA_CONSUMER_KEY: " key ",
  KAFKA_CONSUMER_SECRET: "secret",
  KAFKA_GROUP_ID: "group",
  KAFKA_TOPIC_JSON: "topic",
} satisfies NodeJS.ProcessEnv;

describe("readKafkaSettings", () => {
  it("trims values and leaves the CA location empty when unset", () => {
    const result = readKafkaSettings(FULL_ENV);
    assert.equal(result.ok, true);
    if (!result.ok) return;
    assert.equal(result.settings.consumerKey, "key");
    assert.equal(result.settings.bootstrapServers, "broker-a:9092 , broker-b:9092");
    assert.equal(result.settings.sslCaLocation, null);
  });

  it("reports not-configured when a required value is missing or blank", () => {
    assert.deepEqual(readKafkaSettings({}), { ok: false, reason: "not-configured" });
    assert.deepEqual(readKafkaSettings({ ...FULL_ENV, KAFKA_GROUP_ID: "   " }), {
      ok: false,
      reason: "not-configured",
    });
  });
});

describe("kafkaJsConsumerConfig", () => {
  it("splits brokers and uses plain SASL over TLS by default", () => {
    const result = readKafkaSettings(FULL_ENV);
    assert.equal(result.ok, true);
    if (!result.ok) return;
    const config = kafkaJsConsumerConfig(result.settings);
    assert.deepEqual(config.brokers, ["broker-a:9092", "broker-b:9092"]);
    assert.equal(config.ssl, true);
    assert.deepEqual(config.sasl, { mechanism: "plain", username: "key", password: "secret" });
    assert.equal(config.groupId, "group");
  });

  it("passes a custom CA location to TLS", () => {
    const result = readKafkaSettings({ ...FULL_ENV, KAFKA_SSL_CA_LOCATION: "/etc/ca.pem" });
    assert.equal(result.ok, true);
    if (!result.ok) return;
    assert.deepEqual(kafkaJsConsumerConfig(result.settings).ssl, { ca: ["/etc/ca.pem"] });
  });
});
