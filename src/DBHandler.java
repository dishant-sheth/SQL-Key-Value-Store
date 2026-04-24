
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class DBHandler {

    private static final String INSERT_ENTRY = "INSERT INTO KVTable (k, val, expires_at) VALUES (?, ?, DATE_ADD(NOW(), INTERVAL ? SECOND)) ";
    private static final String UPDATE_ENTRY = "ON DUPLICATE KEY UPDATE val=VALUES(val), expires_at=VALUES(expires_at);";
    // Take shared lock on read to avoid reading 
    private static final String GET_ENTRY = "SELECT val FROM KVTable WHERE k = ? AND is_deleted = 0 AND expires_at > NOW() FOR SHARE";
    // Soft delete only
    private static final String DELETE_ENTRY = "UPDATE KVTable SET is_deleted = 1 WHERE k = ? AND expires_at > NOW() AND is_deleted = 0";
    // Stale entry delete
    private static final String DELETE_STALE_ENTRY = "DELETE FROM KVTable WHERE is_deleted = 1 OR expires_at < NOW() LIMIT ?";

    public DBHandler(){
    }

    private int getShardId(String key){
        if(key.isEmpty()) throw new IllegalArgumentException("Empty key");
        key = key.toLowerCase();
        char startKeyChar = key.charAt(0);
        if(Character.isDigit(startKeyChar)) throw new IllegalArgumentException("Key starting with number not supported");
        // We donot support keys starting with numbers
        return (startKeyChar - 'a')/9;
    }

    public boolean put(String key, String val, long ttl){
        DBConnectionManager dBConnectionManager = DBConnectionManager.getInstance();
        final int shardId = getShardId(key);
        Connection dbConnection = null;
        try{
            dbConnection = dBConnectionManager.getConnection(shardId);
            String upsertQuery = INSERT_ENTRY + UPDATE_ENTRY;
            PreparedStatement preparedStatement = dbConnection.prepareStatement(upsertQuery);
            preparedStatement.setString(1, key);
            preparedStatement.setString(2, val);
            preparedStatement.setLong(3, ttl);

            int rowsAffectedByUpsert = preparedStatement.executeUpdate();

            // Close/return resources.
            preparedStatement.close();
            dBConnectionManager.returnConnection(shardId, dbConnection);

            if(rowsAffectedByUpsert == 0) return false;
        } catch(Exception e){
            e.printStackTrace();
            return false;
        }

        return true;
    }

    public String get(String key){
        String value = "";
        try {
            DBConnectionManager dBConnectionManager = DBConnectionManager.getInstance();
            final int shardId = getShardId(key);
            Connection dbConnection = dBConnectionManager.getConnection(shardId);

            PreparedStatement preparedStatement = dbConnection.prepareStatement(GET_ENTRY);
            preparedStatement.setString(1, key);
            ResultSet resultSet = preparedStatement.executeQuery();

            while(resultSet.next()){
                value = resultSet.getString(1);
            }

            // Close/return resources.
            resultSet.close();
            preparedStatement.close();

            dBConnectionManager.returnConnection(shardId, dbConnection);
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }

        return value;
    }

    private boolean delete(String key){
        try {
            DBConnectionManager dBConnectionManager = DBConnectionManager.getInstance();
            final int shardId = getShardId(key);
            Connection dbConnection = dBConnectionManager.getConnection(shardId);

            PreparedStatement preparedStatement = dbConnection.prepareStatement(DELETE_ENTRY);
            preparedStatement.setString(1, key);

            int rowsSoftDeleted = preparedStatement.executeUpdate();

            preparedStatement.close();

            dBConnectionManager.returnConnection(shardId, dbConnection);

            if(rowsSoftDeleted == 0) return false;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    public boolean deleteStale(int shardId, int deleteLimit){
        try {
            DBConnectionManager dBConnectionManager = DBConnectionManager.getInstance();
            Connection dbConnection = dBConnectionManager.getConnection(shardId);
            
            PreparedStatement preparedStatement = dbConnection.prepareStatement(DELETE_STALE_ENTRY);
            preparedStatement.setInt(1, deleteLimit);
            int rowsDeleted = preparedStatement.executeUpdate();

            preparedStatement.close();
            dBConnectionManager.returnConnection(shardId, dbConnection);
            System.out.println("Deleted " + rowsDeleted + " stale entries");
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

}