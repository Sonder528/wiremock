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

import static com.github.tomakehurst.wiremock.client.WireMock.serverError;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.common.Json;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2;
import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.http.HttpHeaders;
import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class DynamicEchoTransformer implements ResponseDefinitionTransformerV2 {

  public static final String NAME = "dynamic-echo";

  private static final Configuration JSON_PATH_CONFIG =
      Configuration.builder().options(Option.SUPPRESS_EXCEPTIONS).build();

  @Override
  public String getName() {
    return NAME;
  }

  @Override
  public boolean applyGlobally() {
    return false;
  }

  @Override
  public ResponseDefinition transform(ServeEvent serveEvent) {
    try {
      final Request request = serveEvent.getRequest();
      final ResponseDefinition responseDefinition = serveEvent.getResponseDefinition();
      final Parameters parameters = responseDefinition.getTransformerParameters();

      if (!parameters.containsKey("echo")) {
        return responseDefinition;
      }

      Parameters echoConfig = parameters.getParameters("echo");

      ResponseDefinitionBuilder newResponseDefBuilder =
          ResponseDefinitionBuilder.like(responseDefinition);

      Map<String, String> bodyFieldMappings = new LinkedHashMap<>();
      Map<String, String> headerFieldMappings = new LinkedHashMap<>();

      if (echoConfig.containsKey("body")) {
        Parameters bodyConfig = echoConfig.getParameters("body");
        for (Map.Entry<String, Object> entry : bodyConfig.entrySet()) {
          bodyFieldMappings.put(entry.getKey(), String.valueOf(entry.getValue()));
        }
      }

      if (echoConfig.containsKey("headers")) {
        Parameters headerConfig = echoConfig.getParameters("headers");
        for (Map.Entry<String, Object> entry : headerConfig.entrySet()) {
          headerFieldMappings.put(entry.getKey(), String.valueOf(entry.getValue()));
        }
      }

      if (!bodyFieldMappings.isEmpty()) {
        applyBodyEcho(
            newResponseDefBuilder, responseDefinition, request, bodyFieldMappings);
      }

      if (!headerFieldMappings.isEmpty()) {
        applyHeaderEcho(newResponseDefBuilder, responseDefinition, request, headerFieldMappings);
      }

      return newResponseDefBuilder.build();
    } catch (Exception e) {
      return serverError()
          .withHeader("Content-Type", "text/plain")
          .withBody("[ERROR] " + e.getMessage())
          .build();
    }
  }

  private void applyBodyEcho(
      ResponseDefinitionBuilder newResponseDefBuilder,
      ResponseDefinition responseDefinition,
      Request request,
      Map<String, String> fieldMappings) {

    ObjectNode responseJson;
    JsonNode jsonBody = responseDefinition.getJsonBody();
    String textBody = responseDefinition.getTextBody();

    if (jsonBody != null && jsonBody.isObject()) {
      responseJson = (ObjectNode) jsonBody;
    } else if (textBody != null && !textBody.isEmpty()) {
      try {
        JsonNode parsedNode = Json.read(textBody, JsonNode.class);
        if (parsedNode.isObject()) {
          responseJson = (ObjectNode) parsedNode;
        } else {
          responseJson = Json.getObjectMapper().createObjectNode();
        }
      } catch (Exception e) {
        responseJson = Json.getObjectMapper().createObjectNode();
      }
    } else {
      responseJson = Json.getObjectMapper().createObjectNode();
    }

    for (Map.Entry<String, String> entry : fieldMappings.entrySet()) {
      String responseField = entry.getKey();
      String sourcePath = entry.getValue();
      Object value = extractValueFromRequest(request, sourcePath);

      if (value != null) {
        setJsonField(responseJson, responseField, value);
      }
    }

    newResponseDefBuilder.withJsonBody(responseJson);
  }

  private void applyHeaderEcho(
      ResponseDefinitionBuilder newResponseDefBuilder,
      ResponseDefinition responseDefinition,
      Request request,
      Map<String, String> fieldMappings) {

    HttpHeaders originalHeaders = responseDefinition.getHeaders();
    List<HttpHeader> newHeaders = new ArrayList<>(originalHeaders.all());

    for (Map.Entry<String, String> entry : fieldMappings.entrySet()) {
      String responseHeaderName = entry.getKey();
      String sourcePath = entry.getValue();
      Object value = extractValueFromRequest(request, sourcePath);

      if (value != null) {
        newHeaders.removeIf(h -> h.key().equalsIgnoreCase(responseHeaderName));
        newHeaders.add(new HttpHeader(responseHeaderName, String.valueOf(value)));
      }
    }

    newResponseDefBuilder.withHeaders(new HttpHeaders(newHeaders));
  }

  private Object extractValueFromRequest(Request request, String sourcePath) {
    if (sourcePath == null || sourcePath.isEmpty()) {
      return null;
    }

    if (sourcePath.startsWith("request.body.")) {
      String jsonPath = sourcePath.substring("request.body.".length());
      return extractFromRequestBody(request, jsonPath);
    } else if (sourcePath.startsWith("request.header.")) {
      String headerName = sourcePath.substring("request.header.".length());
      return extractFromRequestHeader(request, headerName);
    } else if (sourcePath.startsWith("request.query.")) {
      String paramName = sourcePath.substring("request.query.".length());
      return extractFromRequestQuery(request, paramName);
    } else if (sourcePath.startsWith("request.path.")) {
      String pathSegment = sourcePath.substring("request.path.".length());
      return extractFromRequestPath(request, pathSegment);
    }

    return null;
  }

  private Object extractFromRequestBody(Request request, String jsonPath) {
    String body = request.getBodyAsString();
    if (body == null || body.isEmpty()) {
      return null;
    }

    try {
      DocumentContext context = JsonPath.using(JSON_PATH_CONFIG).parse(body);
      Object value = context.read(jsonPath);
      if (value == null
          || (value instanceof List && ((List<?>) value).isEmpty())
          || (value instanceof Map && ((Map<?, ?>) value).isEmpty())) {
        return null;
      }
      return value;
    } catch (Exception e) {
      return null;
    }
  }

  private Object extractFromRequestHeader(Request request, String headerName) {
    if (request.containsHeader(headerName)) {
      return request.header(headerName).firstValue();
    }
    return null;
  }

  private Object extractFromRequestQuery(Request request, String paramName) {
    String query = request.getUrl();
    if (query == null || !query.contains("?")) {
      return null;
    }

    String queryString = query.substring(query.indexOf("?") + 1);
    String[] params = queryString.split("&");

    for (String param : params) {
      String[] keyValue = param.split("=", 2);
      if (keyValue.length == 2 && keyValue[0].equals(paramName)) {
        return keyValue[1];
      }
    }

    return null;
  }

  private Object extractFromRequestPath(Request request, String pathSegment) {
    String path = request.getUrl();
    if (path == null) {
      return null;
    }

    if (path.contains("?")) {
      path = path.substring(0, path.indexOf("?"));
    }

    String[] segments = path.split("/");

    try {
      int index = Integer.parseInt(pathSegment);
      if (index >= 0 && index < segments.length) {
        return segments[index];
      }
    } catch (NumberFormatException e) {
      for (int i = 0; i < segments.length; i++) {
        if (segments[i].equals(pathSegment)) {
          return i < segments.length - 1 ? segments[i + 1] : null;
        }
      }
    }

    return null;
  }

  private void setJsonField(ObjectNode jsonNode, String fieldPath, Object value) {
    String[] parts = fieldPath.split("\\.");
    ObjectNode currentNode = jsonNode;
    ObjectMapper mapper = Json.getObjectMapper();

    for (int i = 0; i < parts.length - 1; i++) {
      String part = parts[i];
      if (!currentNode.has(part) || !currentNode.get(part).isObject()) {
        currentNode.set(part, mapper.createObjectNode());
      }
      currentNode = (ObjectNode) currentNode.get(part);
    }

    String fieldName = parts[parts.length - 1];
    if (value instanceof String) {
      currentNode.put(fieldName, (String) value);
    } else if (value instanceof Integer) {
      currentNode.put(fieldName, (Integer) value);
    } else if (value instanceof Long) {
      currentNode.put(fieldName, (Long) value);
    } else if (value instanceof Double) {
      currentNode.put(fieldName, (Double) value);
    } else if (value instanceof Boolean) {
      currentNode.put(fieldName, (Boolean) value);
    } else if (value instanceof List) {
      currentNode.set(fieldName, mapper.valueToTree(value));
    } else if (value instanceof Map) {
      currentNode.set(fieldName, mapper.valueToTree(value));
    } else {
      currentNode.put(fieldName, String.valueOf(value));
    }
  }
}
