import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class KVCommandHandler implements HttpHandler {

    private static DBHandler dBHandler;

    private class PutRequest {
        final private String key, value;
        // Default TTL - 10 minutes.
        private long ttl = 600;

        public PutRequest(String key, String value, long ttl){
            this.key = key;
            this.value = value;
            this.ttl = ttl;
        }

        public String getKey(){ return this.key; }
        public String getValue(){ return this.value; }
        public long getTTL(){ return (this.ttl == 0) ? 600 : this.ttl; }

    }

    private class HttpResponse {
        private int statusCode;
        private String response;

        public HttpResponse(int statusCode, String response){
            this.statusCode = statusCode;
            this.response = response;
        }

        public int getStatusCode(){ return this.statusCode; }
        public String getResponse(){ return this.response; }
    }

        // localhost:8080/kvstore?key=xyz
        private HttpResponse get(String queryParams){
            System.out.println(queryParams);
            // Parse HTTP query params
            Map<String, String> paramsMap = new HashMap<>();
            String[] params = queryParams.split("&");
            for(String param: params){
                String[] entry = param.split("=");
                paramsMap.put(entry[0], entry[1]);
            }
            if(!paramsMap.containsKey("key")){
                return new HttpResponse(422, "No key specified to get");
            }

            // Logic to get from DB
            String value = dBHandler.get(paramsMap.get("key"));
            if(value.isEmpty()) return new HttpResponse(400, "Failed to retrieve value");
            return new HttpResponse(200, value);
        }

        /*
        *  "key": "",
        *  "value": "",
        *  "ttl": ""
        */
        private HttpResponse put(InputStream requestBody) throws IOException { 
            StringBuilder bodyBuilder = new StringBuilder();
            BufferedReader bodyBufferedReader = new BufferedReader(new InputStreamReader(requestBody));
            String line = null;
            while((line = bodyBufferedReader.readLine()) != null){
                bodyBuilder.append(line);
            }
            bodyBufferedReader.close();

            Gson gson = new Gson();
            PutRequest putRequest = gson.fromJson(bodyBuilder.toString(), PutRequest.class);
            boolean putSuccessful = dBHandler.put(
            putRequest.getKey(),
            putRequest.getValue(),
            putRequest.getTTL());

            if(putSuccessful){
                return new HttpResponse(200, "Added key-value pair with TTL to store");
            } else {
                return new HttpResponse(400, "Failed to add entry to DB");
            }
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String reqMethod = exchange.getRequestMethod();
            System.out.println(reqMethod);
            HttpResponse httpResponse = null;
            switch (reqMethod) {
                case "GET" -> {
                    httpResponse = get(exchange.getRequestURI().getQuery());
                    break;
                }
                case "PUT" -> {
                    httpResponse = put(exchange.getRequestBody());
                    break;
                }
                case "DELETE" -> {
                }
                default -> {
                    System.err.println("Invalid HTTP request type");;
                }
            }

            if(httpResponse == null){
                httpResponse = new HttpResponse(500, "Failed to process request");
            }

            exchange.sendResponseHeaders(httpResponse.getStatusCode(), httpResponse.getResponse().length());

            try (OutputStream os = exchange.getResponseBody()) {
                os.write(httpResponse.getResponse().getBytes());
                os.close();
            }
        }

        public KVCommandHandler(DBHandler dBH){
            if(dBHandler == null) dBHandler = dBH;
        }
    }