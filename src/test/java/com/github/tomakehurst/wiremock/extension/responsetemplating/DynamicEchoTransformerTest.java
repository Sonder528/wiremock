/*
 * Copyright (C) 2016-2026 Thomas Akehurst
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.tomakehurst.wiremock.extension.responsetemplating;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.matching.MockRequest.mockRequest;
import static com.github.tomakehurst.wiremock.stubbing.ServeEventFactory.newPostMatchServeEvent;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.common.Json;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DynamicEchoTransformerTest {

  private DynamicEchoTransformer transformer;

  @BeforeEach
  public void setup() {
    transformer = new DynamicEchoTransformer();
  }

  private JsonNode getResponseJson(ResponseDefinition responseDefinition) {
    JsonNode jsonBody = responseDefinition.getJsonBody();
    if (jsonBody != null) {
      return jsonBody;
    }
    String textBody = responseDefinition.getBody();
    if (textBody != null && !textBody.isEmpty()) {
      return Json.read(textBody, JsonNode.class);
    }
    textBody = responseDefinition.getTextBody();
    if (textBody != null && !textBody.isEmpty()) {
      return Json.read(textBody, JsonNode.class);
    }
    return null;
  }

  @Test
  public void shouldReturnOriginalResponseWhenNoEchoConfig() {
    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("{\"name\": \"test\"}"),
            aResponse().withBody("{\"status\": \"ok\"}"),
            Parameters.empty());

    assertThat(responseDefinition.getBody(), is("{\"status\": \"ok\"}"));
  }

  @Test
  public void shouldEchoRequestBodyFieldToResponseBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "userId", "request.body.userId",
                        "userName", "request.body.name"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("{\"userId\": 123, \"name\": \"John Doe\"}"),
            aResponse().withBody("{\"status\": \"success\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("success"));
    assertThat(responseJson.get("userId").asInt(), is(123));
    assertThat(responseJson.get("userName").asText(), is("John Doe"));
  }

  @Test
  public void shouldEchoRequestHeaderToResponseBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "requestId", "request.header.X-Request-Id",
                        "correlationId", "request.header.X-Correlation-Id"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest()
                .url("/test")
                .header("X-Request-Id", "req-12345")
                .header("X-Correlation-Id", "corr-67890")
                .body("{}"),
            aResponse().withBody("{\"status\": \"success\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("success"));
    assertThat(responseJson.get("requestId").asText(), is("req-12345"));
    assertThat(responseJson.get("correlationId").asText(), is("corr-67890"));
  }

  @Test
  public void shouldEchoQueryParameterToResponseBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "source", "request.query.source",
                        "version", "request.query.v"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test?source=mobile&v=2.0").body("{}"),
            aResponse().withBody("{\"status\": \"success\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("success"));
    assertThat(responseJson.get("source").asText(), is("mobile"));
    assertThat(responseJson.get("version").asText(), is("2.0"));
  }

  @Test
  public void shouldEchoNestedJsonFieldFromRequestBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "firstName", "request.body.user.firstName",
                        "lastName", "request.body.user.lastName",
                        "city", "request.body.user.address.city"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest()
                .url("/test")
                .body(
                    """
                    {
                      "user": {
                        "firstName": "John",
                        "lastName": "Doe",
                        "address": {
                          "city": "New York",
                          "country": "USA"
                        }
                      }
                    }"""),
            aResponse().withBody("{\"status\": \"success\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("success"));
    assertThat(responseJson.get("firstName").asText(), is("John"));
    assertThat(responseJson.get("lastName").asText(), is("Doe"));
    assertThat(responseJson.get("city").asText(), is("New York"));
  }

  @Test
  public void shouldEchoToNestedResponseField() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "data.userId", "request.body.id",
                        "data.profile.name", "request.body.name",
                        "data.profile.email", "request.body.email"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("{\"id\": 999, \"name\": \"Alice\", \"email\": \"alice@example.com\"}"),
            aResponse().withBody("{\"status\": \"success\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("success"));
    assertThat(responseJson.get("data").get("userId").asInt(), is(999));
    assertThat(responseJson.get("data").get("profile").get("name").asText(), is("Alice"));
    assertThat(responseJson.get("data").get("profile").get("email").asText(), is("alice@example.com"));
  }

  @Test
  public void shouldEchoRequestHeaderToResponseHeader() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "headers",
                    Map.of(
                        "X-Request-Id", "request.header.X-Request-Id",
                        "X-Correlation-Id", "request.header.X-Correlation-Id"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest()
                .url("/test")
                .header("X-Request-Id", "req-abc123")
                .header("X-Correlation-Id", "corr-def456")
                .body("{}"),
            aResponse().withStatus(200).withHeader("Content-Type", "application/json"),
            echoConfig);

    assertThat(responseDefinition.getHeaders().getHeader("Content-Type").firstValue(), is("application/json"));
    assertThat(responseDefinition.getHeaders().getHeader("X-Request-Id").firstValue(), is("req-abc123"));
    assertThat(responseDefinition.getHeaders().getHeader("X-Correlation-Id").firstValue(), is("corr-def456"));
  }

  @Test
  public void shouldEchoBothBodyAndHeaderFields() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "userId", "request.body.userId",
                        "userName", "request.body.name"),
                    "headers",
                    Map.of(
                        "X-Request-Id", "request.header.X-Request-Id"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest()
                .url("/test")
                .header("X-Request-Id", "test-request-id")
                .body("{\"userId\": 42, \"name\": \"Bob\"}"),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.get("userId").asInt(), is(42));
    assertThat(responseJson.get("userName").asText(), is("Bob"));
    assertThat(responseDefinition.getHeaders().getHeader("X-Request-Id").firstValue(), is("test-request-id"));
  }

  @Test
  public void shouldHandleNonExistentFieldsGracefully() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "existingField", "request.body.existing",
                        "nonExistentField", "request.body.nonExistent",
                        "nonExistentHeader", "request.header.X-Non-Existent"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("{\"existing\": \"value\"}"),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.get("existingField").asText(), is("value"));
    assertThat(responseJson.has("nonExistentField"), is(false));
    assertThat(responseJson.has("nonExistentHeader"), is(false));
  }

  @Test
  public void shouldHandleEmptyRequestBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "userId", "request.body.userId"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body(""),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.has("userId"), is(false));
  }

  @Test
  public void shouldHandleInvalidJsonRequestBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "userId", "request.body.userId"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("not valid json"),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.has("userId"), is(false));
  }

  @Test
  public void shouldCreateResponseBodyIfOriginalIsEmpty() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "userId", "request.body.id",
                        "name", "request.body.name"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("{\"id\": 100, \"name\": \"Test User\"}"),
            aResponse().withStatus(200),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("userId").asInt(), is(100));
    assertThat(responseJson.get("name").asText(), is("Test User"));
  }

  @Test
  public void shouldEchoJsonArrayFromRequestBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "items", "request.body.items",
                        "firstItem", "request.body.items[0]"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest().url("/test").body("{\"items\": [\"a\", \"b\", \"c\"]}"),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.get("items").isArray(), is(true));
    assertThat(responseJson.get("items").size(), is(3));
    assertThat(responseJson.get("firstItem").asText(), is("a"));
  }

  @Test
  public void shouldEchoJsonObjectFromRequestBody() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "userInfo", "request.body.user"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest()
                .url("/test")
                .body(
                    """
                    {
                      "user": {
                        "id": 1,
                        "name": "John",
                        "active": true
                      }
                    }"""),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.get("userInfo").isObject(), is(true));
    assertThat(responseJson.get("userInfo").get("id").asInt(), is(1));
    assertThat(responseJson.get("userInfo").get("name").asText(), is("John"));
    assertThat(responseJson.get("userInfo").get("active").asBoolean(), is(true));
  }

  @Test
  public void shouldHandleDifferentValueTypes() {
    Parameters echoConfig =
        Parameters.from(
            Map.of(
                "echo",
                Map.of(
                    "body",
                    Map.of(
                        "intValue", "request.body.intField",
                        "longValue", "request.body.longField",
                        "doubleValue", "request.body.doubleField",
                        "booleanValue", "request.body.booleanField"))));

    ResponseDefinition responseDefinition =
        transform(
            mockRequest()
                .url("/test")
                .body(
                    """
                    {
                      "intField": 42,
                      "longField": 9999999999,
                      "doubleField": 3.14159,
                      "booleanField": true
                    }"""),
            aResponse().withBody("{\"status\": \"ok\"}"),
            echoConfig);

    JsonNode responseJson = getResponseJson(responseDefinition);
    assertThat(responseJson.get("status").asText(), is("ok"));
    assertThat(responseJson.get("intValue").asInt(), is(42));
    assertThat(responseJson.get("longValue").asLong(), is(9999999999L));
    assertThat(responseJson.get("doubleValue").asDouble(), is(3.14159));
    assertThat(responseJson.get("booleanValue").asBoolean(), is(true));
  }

  private ResponseDefinition transform(
      Request request, ResponseDefinitionBuilder responseDefinitionBuilder, Parameters parameters) {
    StubMapping stubMapping =
        post("/test")
            .willReturn(aResponse().withTransformerParameters(parameters))
            .build();
    responseDefinitionBuilder.withTransformerParameters(parameters);
    ServeEvent serveEvent =
        newPostMatchServeEvent(
            LoggedRequest.createFrom(request), responseDefinitionBuilder, stubMapping);
    return transformer.transform(serveEvent);
  }
}
