package acp.cw3.controller;

import acp.cw3.service.SqsConsumerService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/cw3")
public class PipelineController {

    private final SqsConsumerService sqsConsumerService;
    private final LambdaClient lambdaClient;

    public PipelineController(SqsConsumerService sqsConsumerService,
                              LambdaClient lambdaClient) {
        this.sqsConsumerService = sqsConsumerService;
        this.lambdaClient = lambdaClient;
    }

    // Trigger SQS consumption and store results in DynamoDB
    @PostMapping("/process")
    public ResponseEntity<?> processDroneData() {
        try {
            List<Map<String, String>> processed = sqsConsumerService.consumeAndStore();
            return ResponseEntity.ok(Map.of(
                    "status", "success",
                    "processed", processed.size(),
                    "data", processed
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(e.getClass().getName() + ": " + e.getMessage());
        }
    }

    // View all stored drone records from DynamoDB
    @GetMapping("/results")
    public ResponseEntity<?> getResults() {
        try {
            List<Map<String, Object>> results = sqsConsumerService.getStoredResults();
            return ResponseEntity.ok(results);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(e.getClass().getName() + ": " + e.getMessage());
        }
    }

    // Analytics endpoint
    @GetMapping("/analytics")
    public ResponseEntity<?> getAnalytics() {
        try {
            Map<String, Object> analytics = sqsConsumerService.getAnalytics();
            return ResponseEntity.ok(analytics);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(e.getClass().getName() + ": " + e.getMessage());
        }
    }

    // Trigger reporter Lambda to generate fleet summary report
    @PostMapping("/report")
    public ResponseEntity<?> generateReport() {
        try {
            var response = lambdaClient.invoke(InvokeRequest.builder()
                    .functionName("cw3-drone-reporter")
                    .payload(SdkBytes.fromUtf8String("{}"))
                    .build());
            String result = response.payload().asUtf8String();
            return ResponseEntity.ok(Map.of(
                    "status", "report generated",
                    "result", result
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(e.getClass().getName() + ": " + e.getMessage());
        }
    }

    // Health check
    @GetMapping("/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.ok(Map.of(
                "status", "up",
                "service", "cw3-drone-pipeline",
                "features", List.of("S3", "Lambda", "SQS", "DynamoDB", "SNS", "Reporting")
        ));
    }

    // Dashboard UI
    @GetMapping("/dashboard")
    public ResponseEntity<String> dashboard() {
        String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <title>Drone Fleet Monitor</title>
                    <style>
                        body { font-family: Arial, sans-serif; margin: 20px; background: #f0f2f5; }
                        h1 { color: #232f3e; }
                        .card { background: white; padding: 20px; border-radius: 8px;
                                margin-bottom: 20px; box-shadow: 0 2px 4px rgba(0,0,0,0.1); }
                        table { width: 100%; border-collapse: collapse; }
                        th { background: #232f3e; color: white; padding: 10px; text-align: left; }
                        td { padding: 10px; border-bottom: 1px solid #eee; }
                        .critical { background: #ffe0e0; }
                        .ok { background: #e0ffe0; }
                        .badge { padding: 3px 8px; border-radius: 12px; font-size: 12px; }
                        .neg { background: #ff4444; color: white; }
                        .pos { background: #44bb44; color: white; }
                        .neu { background: #aaaaaa; color: white; }
                        button { background: #ff9900; color: white; border: none;
                                 padding: 10px 20px; border-radius: 4px; cursor: pointer; }
                        button:hover { background: #e68900; }
                        .stats { display: flex; gap: 20px; }
                        .stat { background: white; padding: 15px; border-radius: 8px;
                                flex: 1; text-align: center; box-shadow: 0 2px 4px rgba(0,0,0,0.1); }
                        .stat h2 { margin: 0; color: #232f3e; font-size: 2em; }
                        .stat p { margin: 5px 0 0; color: #666; }
                    </style>
                </head>
                <body>
                    <h1>Drone Fleet Intelligence Monitor</h1>
                    <div class="card">
                        <button onclick="processData()">Process SQS Messages</button>
                        <button onclick="loadData()" style="margin-left:10px; background:#232f3e;">
                            Refresh Data</button>
                        <button onclick="generateReport()" style="margin-left:10px; background:#1a7f37;">
                            Generate Report</button>
                    </div>
                    <div class="stats" id="stats"></div>
                    <br>
                    <div class="card">
                        <h2>Drone Records</h2>
                        <table id="droneTable">
                            <thead>
                                <tr>
                                    <th>Drone ID</th>
                                    <th>Location</th>
                                    <th>Altitude</th>
                                    <th>Battery</th>
                                    <th>Status</th>
                                    <th>Sentiment</th>
                                    <th>Critical</th>
                                </tr>
                            </thead>
                            <tbody id="tableBody"></tbody>
                        </table>
                    </div>
                    <div class="card" id="reportCard" style="display:none">
                        <h2>Latest Fleet Report</h2>
                        <pre id="reportContent" style="background:#f5f5f5; padding:10px; border-radius:4px;"></pre>
                    </div>
                    <script>
                        async function loadData() {
                            const res = await fetch('/api/v1/cw3/results');
                            const data = await res.json();
                            const body = document.getElementById('tableBody');
                            body.innerHTML = '';
                            data.filter(d => d.drone_id).forEach(d => {
                                const row = document.createElement('tr');
                                row.className = d.critical === 'true' ? 'critical' : 'ok';
                                const sentiment = d.sentiment || 'N/A';
                                const badgeClass = sentiment === 'NEGATIVE' ? 'neg' :
                                                   sentiment === 'POSITIVE' ? 'pos' : 'neu';
                                row.innerHTML = `
                                    <td>${d.drone_id}</td>
                                    <td>${d.location}</td>
                                    <td>${d.altitude}m</td>
                                    <td>${d.battery}%</td>
                                    <td>${d.status}</td>
                                    <td><span class="badge ${badgeClass}">${sentiment}</span></td>
                                    <td>${d.critical === 'true' ? 'YES' : 'NO'}</td>`;
                                body.appendChild(row);
                            });

                            const analytics = await fetch('/api/v1/cw3/analytics');
                            const stats = await analytics.json();
                            document.getElementById('stats').innerHTML = `
                                <div class="stat"><h2>${stats.totalDrones}</h2><p>Total Drones</p></div>
                                <div class="stat"><h2>${stats.averageBattery}%</h2><p>Avg Battery</p></div>
                                <div class="stat"><h2>${stats.criticalCount}</h2><p>Critical Alerts</p></div>`;
                        }

                        async function processData() {
                            await fetch('/api/v1/cw3/process', {method: 'POST'});
                            await loadData();
                        }

                        async function generateReport() {
                            const res = await fetch('/api/v1/cw3/report', {method: 'POST'});
                            const data = await res.json();
                            const parsed = JSON.parse(data.result);
                            const body = JSON.parse(parsed.body);
                            document.getElementById('reportCard').style.display = 'block';
                            document.getElementById('reportContent').textContent =
                                JSON.stringify(body, null, 2);
                        }

                        loadData();
                    </script>
                </body>
                </html>
                """;
        return ResponseEntity.ok()
                .header("Content-Type", "text/html")
                .body(html);
    }
}