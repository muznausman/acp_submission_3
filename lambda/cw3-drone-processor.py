import json
import boto3
import csv
import io
import uuid
from datetime import datetime

s3 = boto3.client('s3')
sqs = boto3.client('sqs')
dynamodb = boto3.resource('dynamodb')

QUEUE_NAME = 'cw3-drone-queue'
TABLE_NAME = 'cw3-drone-results'

def lambda_handler(event, context):
    bucket = event['Records'][0]['s3']['bucket']['name']
    key = event['Records'][0]['s3']['object']['key']
    response = s3.get_object(Bucket=bucket, Key=key)
    content = response['Body'].read().decode('utf-8')
    sqs_response = sqs.get_queue_url(QueueName=QUEUE_NAME)
    queue_url = sqs_response['QueueUrl']
    reader = csv.DictReader(io.StringIO(content))
    count = 0
    low_battery_drones = []
    for row in reader:
        message = {
            'uid': 's2883214',
            'filename': key,
            'data': dict(row),
            'timestamp': datetime.utcnow().isoformat()
        }
        sqs.send_message(QueueUrl=queue_url, MessageBody=json.dumps(message))
        battery = int(row.get('battery', 100))
        if battery < 50:
            low_battery_drones.append(f"Drone {row['id']} at {row['location']} - battery: {battery}%")
        count += 1
    table = dynamodb.Table(TABLE_NAME)
    table.put_item(Item={
        'id': str(uuid.uuid4()),
        'filename': key,
        'rows_processed': count,
        'status': 'sent_to_sqs',
        'timestamp': datetime.utcnow().isoformat()
    })
    return {'statusCode': 200, 'body': json.dumps(f'Processed {count} rows from {key}')}