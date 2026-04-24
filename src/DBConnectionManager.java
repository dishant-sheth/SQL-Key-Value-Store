
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

public class DBConnectionManager {

    private static DBConnectionManager dBConnectionManager;
    //Only for debugging
    Map<Connection, String> connectionIDMap = new HashMap<>();

    // 3 Logical Shards
    public final int NUM_DB_SHARDS = 3;
    private final int CONNECTION_POOL_SIZE = 10;
    private final String[] logicalShardDbNames = {"KVStore", "KVStore2", "KVStore3"};
    BlockingQueue<Connection>[] shardConnectionPools = new BlockingQueue[NUM_DB_SHARDS];

    public Connection getConnection(int SHARD_ID) throws Exception {
        Connection c = shardConnectionPools[SHARD_ID].take();
        // If connection has timed out, create ONE and add to pool.
        if(!c.isValid(5)){
            populateConnectionPool(SHARD_ID, logicalShardDbNames[SHARD_ID], 1);
        }
        System.out.println("Taking connection " + connectionIDMap.get(c));
        return c;
    }

    public void returnConnection(int SHARD_ID, Connection c) throws Exception {
        System.out.println("Returning connection " + connectionIDMap.get(c));
        shardConnectionPools[SHARD_ID].put(c);
    }

    private void createConnectionPools(){
        for(int i=0; i<NUM_DB_SHARDS; ++i){
            shardConnectionPools[i] = new ArrayBlockingQueue<>(CONNECTION_POOL_SIZE);
            populateConnectionPool(i, logicalShardDbNames[i], CONNECTION_POOL_SIZE);
        }
    }

    private void populateConnectionPool(int SHARD_ID, String dbName, int numConnections){
        for(int i=0; i<numConnections; ++i){
            try {
                final String connString = "jdbc:mysql://localhost:3306/" + dbName;
                Connection connection = DriverManager.getConnection(
                    connString, "root", "password123"
                );
                shardConnectionPools[SHARD_ID].put(connection);
                connectionIDMap.put(connection, SHARD_ID + "|" + i);
            } catch(Exception e){
                e.printStackTrace();
            }
        }
    }

    public void start(){
        createConnectionPools();
    }

     public void stop(){
        try {
            for(int i=0; i<NUM_DB_SHARDS; ++i){
                while(!shardConnectionPools[i].isEmpty()){
                shardConnectionPools[i].take().close();
            }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private DBConnectionManager(){
        //DO NOTHING
    }

    public static DBConnectionManager getInstance(){
        if(dBConnectionManager == null) dBConnectionManager = new DBConnectionManager();
        return dBConnectionManager;
    }
}