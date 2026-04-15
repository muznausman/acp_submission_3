# CW3 — Intelligent Drone Fleet Monitoring Pipeline

## Overview
An event-driven, serverless drone fleet monitoring system built on AWS.
A single CSV upload to S3 automatically triggers a full pipeline — parsing,
queuing, health analysis, alerting, and report generation — with no manual
intervention required.

## AWS Infrastructure Required
All resources should be in the same region (eu-north-1):

- **S3 Bucket:** `cw3-drone-uploads-s2883214`
- **SQS Queue:** `cw3-drone-queue` (Standard queue)
- **DynamoDB Table:** `cw3-drone-results` (Partition key: `id`, type: String)
- **SNS Topic:** `cw3-drone-alerts` (with confirmed email subscription)
- **Lambda 1:** `cw3-drone-processor` (Python 3.12, triggered by S3 upload)
- **Lambda 2:** `cw3-drone-reporter` (Python 3.12, invoked on demand)

## Lambda Functions
Upload the Python files from the `lambda/` folder to their respective Lambda functions in the AWS Console:
- `lambda/cw3-drone-processor.py` → `cw3-drone-processor`
- `lambda/cw3-drone-reporter.py` → `cw3-drone-reporter`

## IAM Permissions Required
Create a dedicated IAM user with the following policies:
- AmazonSQSFullAccess
- AmazonDynamoDBFullAccess
- AmazonS3ReadOnlyAccess
- AmazonSNSFullAccess
- AWSLambdaRole

## Configuration
Copy `application.properties.example` to `application.properties` and fill in your AWS credentials:

    AWS_ACCESS_KEY=your_access_key
    AWS_SECRET_KEY=your_secret_key
    AWS_REGION=eu-north-1
    SQS_QUEUE_NAME=cw3-drone-queue
    DYNAMO_TABLE_NAME=cw3-drone-results
    SNS_TOPIC_ARN=your_sns_topic_arn

## Build and Run

### Local
```bash
./mvnw package -DskipTests
java -jar target/cw3-0.0.1-SNAPSHOT.jar
```

### Docker
```bash
docker buildx build --platform=linux/amd64,linux/arm64 -t acp-cw3 --load .
docker run -p 8080:8080 \
  -e AWS_ACCESS_KEY=xxx \
  -e AWS_SECRET_KEY=xxx \
  -e AWS_REGION=eu-north-1 \
  -e SQS_QUEUE_NAME=cw3-drone-queue \
  -e DYNAMO_TABLE_NAME=cw3-drone-results \
  -e SNS_TOPIC_ARN=xxx \
  acp-cw3
```

## API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/v1/cw3/process` | Consume SQS messages, analyse and store |
| POST | `/api/v1/cw3/report` | Generate fleet summary report to S3 |
| GET | `/api/v1/cw3/dashboard` | Live web dashboard |
| GET | `/api/v1/cw3/analytics` | Fleet analytics JSON |
| GET | `/api/v1/cw3/results` | All stored drone records |
| GET | `/api/v1/cw3/health` | Service health check |

## How to Test
1. Upload a CSV file to your S3 bucket
2. Wait 15 seconds for Lambda to process
3. Visit `http://localhost:8080/api/v1/cw3/dashboard`
4. Click **Process SQS Messages** (click twice for larger uploads)
5. Check your email for any critical drone alerts
6. Click **Generate Report** for a fleet summary