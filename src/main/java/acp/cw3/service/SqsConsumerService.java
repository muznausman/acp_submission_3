package acp.cw3.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;

import java.util.*;

@Service
public class SqsConsumerService {

    private final SqsClient sqsClient;
    private final DynamoDbClient dynamoDbClient;
    private final SnsClient snsClient;
    private final ObjectMapper mapper = new ObjectMapper();

    @Value("${SQS_QUEUE_NAME}")
    private String queueName;

    @Value("${DYNAMO_TABLE_NAME}")
    private String tableName;

    @Value("${SNS_TOPIC_ARN}")
    private String snsTopicArn;

    public SqsConsumerService(SqsClient sqsClient,
                              DynamoDbClient dynamoDbClient,
                              SnsClient snsClient) {
        this.sqsClient = sqsClient;
        this.dynamoDbClient = dynamoDbClient;
        this.snsClient = snsClient;
    }

    // Rule-based sentiment analysis
    private String analyseSentiment(int battery, String status) {
        if (battery < 30 || status.equalsIgnoreCase("emergency") ||
                status.equalsIgnoreCase("critical")) {
            return "NEGATIVE";
        } else if (battery < 50 || status.equalsIgnoreCase("returning")) {
            return "MIXED";
        } else {
            return "POSITIVE";
        }
    }

    public List<Map<String, String>> consumeAndStore() throws Exception {
        GetQueueUrlResponse urlResponse = sqsClient.getQueueUrl(
                GetQueueUrlRequest.builder().queueName(queueName).build());
        String queueUrl = urlResponse.queueUrl();

        List<Map<String, String>> processed = new ArrayList<>();

        ReceiveMessageResponse response = sqsClient.receiveMessage(
                ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(10)
                        .waitTimeSeconds(5)
                        .build());

        for (Message message : response.messages()) {
            JsonNode body = mapper.readTree(message.body());
            JsonNode data = body.path("data");

            String id = data.path("id").asText();
            String location = data.path("location").asText();
            String altitude = data.path("altitude").asText();
            String battery = data.path("battery").asText();
            String status = data.path("status").asText();
            String filename = body.path("filename").asText();
            String timestamp = body.path("timestamp").asText();

            int batteryInt = 100;
            try { batteryInt = Integer.parseInt(battery); } catch (Exception ignored) {}

            String sentiment = analyseSentiment(batteryInt, status);
            boolean isCritical = sentiment.equals("NEGATIVE");

            // Store in DynamoDB
            Map<String, AttributeValue> item = new HashMap<>();
            item.put("id", AttributeValue.builder().s(id + "-" + timestamp).build());
            item.put("drone_id", AttributeValue.builder().s(id).build());
            item.put("location", AttributeValue.builder().s(location).build());
            item.put("altitude", AttributeValue.builder().s(altitude).build());
            item.put("battery", AttributeValue.builder().s(battery).build());
            item.put("status", AttributeValue.builder().s(status).build());
            item.put("filename", AttributeValue.builder().s(filename).build());
            item.put("timestamp", AttributeValue.builder().s(timestamp).build());
            item.put("sentiment", AttributeValue.builder().s(sentiment).build());
            item.put("critical", AttributeValue.builder().s(String.valueOf(isCritical)).build());

            dynamoDbClient.putItem(PutItemRequest.builder()
                    .tableName(tableName)
                    .item(item)
                    .build());

            // Send SNS alert if critical
            if (isCritical) {
                snsClient.publish(PublishRequest.builder()
                        .topicArn(snsTopicArn)
                        .subject("🚁 Critical Drone Alert - " + id)
                        .message(String.format(
                                "CRITICAL ALERT\nDrone: %s\nLocation: %s\nBattery: %s%%\nStatus: %s\nSentiment: %s",
                                id, location, battery, status, sentiment))
                        .build());
            }

            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());

            Map<String, String> result = new HashMap<>();
            result.put("id", id);
            result.put("location", location);
            result.put("battery", battery);
            result.put("status", status);
            result.put("sentiment", sentiment);
            result.put("critical", String.valueOf(isCritical));
            processed.add(result);
        }

        return processed;
    }

    public Map<String, Object> getAnalytics() {
        var scanResponse = dynamoDbClient.scan(
                ScanRequest.builder().tableName(tableName).build());

        int totalDrones = 0;
        int criticalCount = 0;
        double totalBattery = 0;
        Map<String, Integer> statusCount = new HashMap<>();

        for (Map<String, AttributeValue> item : scanResponse.items()) {
            if (!item.containsKey("drone_id")) continue;
            totalDrones++;

            String battery = item.getOrDefault("battery",
                    AttributeValue.builder().s("0").build()).s();
            String critical = item.getOrDefault("critical",
                    AttributeValue.builder().s("false").build()).s();
            String status = item.getOrDefault("status",
                    AttributeValue.builder().s("unknown").build()).s();

            try { totalBattery += Double.parseDouble(battery); } catch (Exception ignored) {}
            if ("true".equals(critical)) criticalCount++;
            statusCount.merge(status, 1, Integer::sum);
        }

        Map<String, Object> analytics = new HashMap<>();
        analytics.put("totalDrones", totalDrones);
        analytics.put("criticalCount", criticalCount);
        analytics.put("averageBattery", totalDrones > 0 ?
                Math.round(totalBattery / totalDrones * 10.0) / 10.0 : 0);
        analytics.put("statusBreakdown", statusCount);
        return analytics;
    }

    public List<Map<String, Object>> getStoredResults() {
        List<Map<String, Object>> results = new ArrayList<>();
        var scanResponse = dynamoDbClient.scan(
                ScanRequest.builder().tableName(tableName).build());
        for (Map<String, AttributeValue> item : scanResponse.items()) {
            Map<String, Object> row = new HashMap<>();
            item.forEach((k, v) -> row.put(k, v.s()));
            results.add(row);
        }
        return results;
    }
}