import json
import boto3
from datetime import datetime

dynamodb = boto3.resource('dynamodb')
s3 = boto3.client('s3')

TABLE_NAME = 'cw3-drone-results'
BUCKET_NAME = 'cw3-drone-uploads-s2883214'

def lambda_handler(event, context):
    table = dynamodb.Table(TABLE_NAME)
    response = table.scan()
    items = response['Items']
    drones = [i for i in items if i.get('drone_id') and i.get('battery')]
    total = len(drones)
    critical = [d for d in drones if d.get('critical') == 'true']
    healthy = [d for d in drones if d.get('sentiment') == 'POSITIVE']
    batteries = []
    for d in drones:
        try:
            b = float(d.get('battery', 0))
            if b > 0:
                batteries.append(b)
        except (ValueError, TypeError):
            pass
    avg_battery = round(sum(batteries) / len(batteries), 1) if batteries else 0
    status_counts = {}
    for d in drones:
        s = d.get('status', 'unknown')
        status_counts[s] = status_counts.get(s, 0) + 1
    location_counts = {}
    for d in drones:
        l = d.get('location', 'unknown')
        location_counts[l] = location_counts.get(l, 0) + 1
    report = {
        'generated_at': datetime.utcnow().isoformat(),
        'summary': {
            'total_drones': total,
            'critical_count': len(critical),
            'healthy_count': len(healthy),
            'average_battery': avg_battery
        },
        'status_breakdown': status_counts,
        'location_breakdown': location_counts,
        'critical_drones': [{'drone_id': d.get('drone_id'), 'location': d.get('location'), 'battery': d.get('battery'), 'status': d.get('status')} for d in critical]
    }
    filename = f"reports/fleet-report-{datetime.utcnow().strftime('%Y%m%d-%H%M%S')}.json"
    s3.put_object(Bucket=BUCKET_NAME, Key=filename, Body=json.dumps(report, indent=2), ContentType='application/json')
    return {'statusCode': 200, 'body': json.dumps({'message': f'Report saved to s3://{BUCKET_NAME}/{filename}', 'summary': report['summary']})}