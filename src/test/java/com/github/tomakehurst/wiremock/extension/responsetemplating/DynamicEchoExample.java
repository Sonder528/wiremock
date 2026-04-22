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
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.common.Json;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DynamicEchoExample {

  private WireMockServer wireMockServer;
  private WireMockTestClient testClient;

  @BeforeEach
  public void setup() {
    wireMockServer =
        new WireMockServer(options().dynamicPort().extensions(new DynamicEchoTransformer()));
    wireMockServer.start();
    testClient = new WireMockTestClient(wireMockServer.port());
  }

  @AfterEach
  public void teardown() {
    if (wireMockServer != null) {
      wireMockServer.stop();
    }
  }

  @Test
  public void example1_EchoRequestBodyFieldsToResponseBody() {
    System.out.println("=== 示例 1: 将请求体字段回写到响应体 ===");

    wireMockServer.stubFor(
        post(urlEqualTo("/api/users"))
            .willReturn(
                aResponse()
                    .withStatus(201)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"status\": \"created\", \"message\": \"User created successfully\"}")
                    .withTransformer("dynamic-echo")
                    .withTransformerParameters(
                        Parameters.from(
                            Json.objectToMap(
                                Json.read(
                                    """
                                    {
                                      "echo": {
                                        "body": {
                                          "userId": "request.body.id",
                                          "userName": "request.body.name",
                                          "userEmail": "request.body.email",
                                          "userAge": "request.body.age"
                                        }
                                      }
                                    }"""))))));

    String requestBody =
        """
        {
          "id": 1001,
          "name": "张三",
          "email": "zhangsan@example.com",
          "age": 28,
          "address": {
            "city": "北京",
            "country": "中国"
          }
        }""";

    System.out.println("请求体:");
    System.out.println(requestBody);

    WireMockResponse response = testClient.postWithBody("/api/users", requestBody, "application/json", "UTF-8");

    System.out.println("\n响应状态码: " + response.statusCode());
    System.out.println("响应体:");
    System.out.println(response.content());

    assertThat(response.statusCode(), is(201));

    var responseJson = Json.read(response.content(), java.util.Map.class);
    assertThat(responseJson.get("status"), is("created"));
    assertThat(responseJson.get("userId"), is(1001));
    assertThat(responseJson.get("userName"), is("张三"));
    assertThat(responseJson.get("userEmail"), is("zhangsan@example.com"));
    assertThat(responseJson.get("userAge"), is(28));
  }

  @Test
  public void example2_EchoRequestHeadersToResponseBody() {
    System.out.println("\n=== 示例 2: 将请求头回写到响应体 ===");

    wireMockServer.stubFor(
        get(urlEqualTo("/api/echo-headers"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"status\": \"ok\"}")
                    .withTransformer("dynamic-echo")
                    .withTransformerParameters(
                        Parameters.from(
                            Json.objectToMap(
                                Json.read(
                                    """
                                    {
                                      "echo": {
                                        "body": {
                                          "requestId": "request.header.X-Request-Id",
                                          "correlationId": "request.header.X-Correlation-Id",
                                          "clientVersion": "request.header.X-Client-Version"
                                        }
                                      }
                                    }"""))))));

    System.out.println("发送请求，包含以下请求头:");
    System.out.println("  X-Request-Id: req-abc-12345");
    System.out.println("  X-Correlation-Id: corr-xyz-67890");
    System.out.println("  X-Client-Version: 2.5.0");

    WireMockResponse response =
        testClient.get(
            "/api/echo-headers",
            "X-Request-Id", "req-abc-12345",
            "X-Correlation-Id", "corr-xyz-67890",
            "X-Client-Version", "2.5.0");

    System.out.println("\n响应状态码: " + response.statusCode());
    System.out.println("响应体:");
    System.out.println(response.content());

    assertThat(response.statusCode(), is(200));

    var responseJson = Json.read(response.content(), java.util.Map.class);
    assertThat(responseJson.get("status"), is("ok"));
    assertThat(responseJson.get("requestId"), is("req-abc-12345"));
    assertThat(responseJson.get("correlationId"), is("corr-xyz-67890"));
    assertThat(responseJson.get("clientVersion"), is("2.5.0"));
  }

  @Test
  public void example3_EchoQueryParametersToResponseBody() {
    System.out.println("\n=== 示例 3: 将查询参数回写到响应体 ===");

    wireMockServer.stubFor(
        get(urlPathEqualTo("/api/search"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"status\": \"success\", \"results\": []}")
                    .withTransformer("dynamic-echo")
                    .withTransformerParameters(
                        Parameters.from(
                            Json.objectToMap(
                                Json.read(
                                    """
                                    {
                                      "echo": {
                                        "body": {
                                          "searchKeyword": "request.query.keyword",
                                          "pageNumber": "request.query.page",
                                          "pageSize": "request.query.size",
                                          "sortBy": "request.query.sort"
                                        }
                                      }
                                    }"""))))));

    String url = "/api/search?keyword=wiremock&page=1&size=20&sort=createdAt";
    System.out.println("请求 URL: " + url);

    WireMockResponse response = testClient.get(url);

    System.out.println("\n响应状态码: " + response.statusCode());
    System.out.println("响应体:");
    System.out.println(response.content());

    assertThat(response.statusCode(), is(200));

    var responseJson = Json.read(response.content(), java.util.Map.class);
    assertThat(responseJson.get("status"), is("success"));
    assertThat(responseJson.get("searchKeyword"), is("wiremock"));
    assertThat(responseJson.get("pageNumber"), is("1"));
    assertThat(responseJson.get("pageSize"), is("20"));
    assertThat(responseJson.get("sortBy"), is("createdAt"));
  }

  @Test
  public void example4_EchoToNestedResponseFields() {
    System.out.println("\n=== 示例 4: 回写到嵌套的响应字段 ===");

    wireMockServer.stubFor(
        post(urlEqualTo("/api/orders"))
            .willReturn(
                aResponse()
                    .withStatus(201)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"status\": \"created\"}")
                    .withTransformer("dynamic-echo")
                    .withTransformerParameters(
                        Parameters.from(
                            Json.objectToMap(
                                Json.read(
                                    """
                                    {
                                      "echo": {
                                        "body": {
                                          "data.orderId": "request.body.orderId",
                                          "data.customerInfo.name": "request.body.customer.name",
                                          "data.customerInfo.email": "request.body.customer.email",
                                          "data.productInfo.productName": "request.body.product.name",
                                          "data.productInfo.quantity": "request.body.product.quantity"
                                        }
                                      }
                                    }"""))))));

    String requestBody =
        """
        {
          "orderId": "ORD-2024-001",
          "customer": {
            "name": "李四",
            "email": "lisi@example.com",
            "phone": "13800138000"
          },
          "product": {
            "name": "WireMock 高级教程",
            "quantity": 2,
            "price": 99.99
          }
        }""";

    System.out.println("请求体:");
    System.out.println(requestBody);

    WireMockResponse response = testClient.postWithBody("/api/orders", requestBody, "application/json", "UTF-8");

    System.out.println("\n响应状态码: " + response.statusCode());
    System.out.println("响应体:");
    System.out.println(response.content());

    assertThat(response.statusCode(), is(201));

    var responseJson = Json.read(response.content(), java.util.Map.class);
    assertThat(responseJson.get("status"), is("created"));

    @SuppressWarnings("unchecked")
    var data = (java.util.Map<String, Object>) responseJson.get("data");
    assertThat(data.get("orderId"), is("ORD-2024-001"));

    @SuppressWarnings("unchecked")
    var customerInfo = (java.util.Map<String, Object>) data.get("customerInfo");
    assertThat(customerInfo.get("name"), is("李四"));
    assertThat(customerInfo.get("email"), is("lisi@example.com"));

    @SuppressWarnings("unchecked")
    var productInfo = (java.util.Map<String, Object>) data.get("productInfo");
    assertThat(productInfo.get("productName"), is("WireMock 高级教程"));
    assertThat(productInfo.get("quantity"), is(2));
  }

  @Test
  public void example5_EchoRequestHeadersToResponseHeaders() {
    System.out.println("\n=== 示例 5: 将请求头回写到响应头 ===");

    wireMockServer.stubFor(
        post(urlEqualTo("/api/trace"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"status\": \"ok\"}")
                    .withTransformer("dynamic-echo")
                    .withTransformerParameters(
                        Parameters.from(
                            Json.objectToMap(
                                Json.read(
                                    """
                                    {
                                      "echo": {
                                        "headers": {
                                          "X-Request-Id": "request.header.X-Request-Id",
                                          "X-Correlation-Id": "request.header.X-Correlation-Id",
                                          "X-Trace-Id": "request.header.X-Trace-Id"
                                        },
                                        "body": {
                                          "requestId": "request.header.X-Request-Id"
                                        }
                                      }
                                    }"""))))));

    System.out.println("发送请求，包含以下请求头:");
    System.out.println("  X-Request-Id: trace-001");
    System.out.println("  X-Correlation-Id: corr-abc-001");
    System.out.println("  X-Trace-Id: trace-xyz-001");

    WireMockResponse response =
        testClient.postWithBody(
            "/api/trace",
            "{}",
            "application/json",
            "UTF-8",
            "X-Request-Id", "trace-001",
            "X-Correlation-Id", "corr-abc-001",
            "X-Trace-Id", "trace-xyz-001");

    System.out.println("\n响应状态码: " + response.statusCode());
    System.out.println("响应头:");
    System.out.println("  Content-Type: " + response.firstHeader("Content-Type"));
    System.out.println("  X-Request-Id: " + response.firstHeader("X-Request-Id"));
    System.out.println("  X-Correlation-Id: " + response.firstHeader("X-Correlation-Id"));
    System.out.println("  X-Trace-Id: " + response.firstHeader("X-Trace-Id"));
    System.out.println("\n响应体:");
    System.out.println(response.content());

    assertThat(response.statusCode(), is(200));
    assertThat(response.firstHeader("X-Request-Id"), is("trace-001"));
    assertThat(response.firstHeader("X-Correlation-Id"), is("corr-abc-001"));
    assertThat(response.firstHeader("X-Trace-Id"), is("trace-xyz-001"));
  }

  @Test
  public void example6_ComplexScenarioWithMixedSources() {
    System.out.println("\n=== 示例 6: 复杂场景 - 混合来源的字段回写 ===");

    wireMockServer.stubFor(
        post(urlPathEqualTo("/api/complex"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"status\": \"processed\"}")
                    .withTransformer("dynamic-echo")
                    .withTransformerParameters(
                        Parameters.from(
                            Json.objectToMap(
                                Json.read(
                                    """
                                    {
                                      "echo": {
                                        "body": {
                                          "userId": "request.body.user.id",
                                          "userName": "request.body.user.name",
                                          "requestId": "request.header.X-Request-Id",
                                          "sourceSystem": "request.query.source",
                                          "nested.deep.value": "request.body.deep.nested.field"
                                        },
                                        "headers": {
                                          "X-Processed-Request-Id": "request.header.X-Request-Id"
                                        }
                                      }
                                    }"""))))));

    String url = "/api/complex?source=mobile-app";
    String requestBody =
        """
        {
          "user": {
            "id": 999,
            "name": "王五",
            "role": "admin"
          },
          "deep": {
            "nested": {
              "field": "some-deep-value"
            }
          }
        }""";

    System.out.println("请求 URL: " + url);
    System.out.println("请求体:");
    System.out.println(requestBody);
    System.out.println("请求头: X-Request-Id = complex-001");

    WireMockResponse response =
        testClient.postWithBody(
            url,
            requestBody,
            "application/json",
            "UTF-8",
            "X-Request-Id", "complex-001");

    System.out.println("\n响应状态码: " + response.statusCode());
    System.out.println("响应头 X-Processed-Request-Id: " + response.firstHeader("X-Processed-Request-Id"));
    System.out.println("响应体:");
    System.out.println(response.content());

    assertThat(response.statusCode(), is(200));
    assertThat(response.firstHeader("X-Processed-Request-Id"), is("complex-001"));

    var responseJson = Json.read(response.content(), java.util.Map.class);
    assertThat(responseJson.get("status"), is("processed"));
    assertThat(responseJson.get("userId"), is(999));
    assertThat(responseJson.get("userName"), is("王五"));
    assertThat(responseJson.get("requestId"), is("complex-001"));
    assertThat(responseJson.get("sourceSystem"), is("mobile-app"));

    @SuppressWarnings("unchecked")
    var nested = (java.util.Map<String, Object>) ((java.util.Map<String, Object>) responseJson.get("nested")).get("deep");
    assertThat(nested.get("value"), is("some-deep-value"));
  }
}
