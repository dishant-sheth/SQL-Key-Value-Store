import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class Main {

    private EntryInvalidator[] entryInvalidators;
    private DBHandler dBHandler;

    public void startServer(final DBHandler dBHandler){
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress(8080), 0);
            httpServer.createContext("/kvstore", new KVCommandHandler(dBHandler));
            ThreadPoolExecutor poolExecutor = new ThreadPoolExecutor(5, 10, 5000, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<Runnable>(100));
            httpServer.setExecutor(poolExecutor);
            httpServer.start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void startStaleEntryInvalidator(final DBHandler dBHandler){
        for(int i=0; i<DBConnectionManager.getInstance().NUM_DB_SHARDS; ++i){
            entryInvalidators[i] = new EntryInvalidator(dBHandler, Instant.now(), i);
            Thread bgThread = new Thread(entryInvalidators[i]);
            bgThread.start();
        }
    }

    public void run(){
        DBConnectionManager dBConnectionManager = DBConnectionManager.getInstance();
        dBConnectionManager.start();
        dBHandler = new DBHandler();
        entryInvalidators = new EntryInvalidator[dBConnectionManager.NUM_DB_SHARDS];
        startServer(dBHandler);
        startStaleEntryInvalidator(dBHandler);
        Runtime.getRuntime().addShutdownHook(new Thread( () -> {
            for(EntryInvalidator ei: entryInvalidators){
                ei.killThread();
            }
            dBConnectionManager.stop();
        }));
    }

    public static void main(String[] args) {
        Main main = new Main();
        main.run();
    }

}