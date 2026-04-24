
import java.time.Duration;
import java.time.Instant;

/*
    This is a BG thread that is expected to delete stale rows
    Make it run every 1 minute
*/
public class EntryInvalidator implements Runnable {

    private static DBHandler dBHandler;
    private Instant prevRunFinishTime;
    private final long DURATION_BETWEEN_RUNS = 120;
    private final int DELETE_LIMIT = 100;
    private final int shardId;

    private boolean killSwitch = false;

    public EntryInvalidator(DBHandler dBH, Instant startTime, int shardId){
        if(dBHandler == null) dBHandler = dBH;
        this.prevRunFinishTime = startTime;
        this.shardId = shardId;
    }

    public void killThread(){
        killSwitch = true;
    }

    @Override
    public void run(){
        while (true) { 
            if(killSwitch) break;
            Instant now = Instant.now();
            long timeSinceLastRun = Duration.between(prevRunFinishTime, now).getSeconds();
            try {
                if(timeSinceLastRun >= DURATION_BETWEEN_RUNS){
                    System.out.println("Starting stale entry detection for shard " + shardId + " at " + now.toString());
                    boolean deletedStaleRows = dBHandler.deleteStale(shardId, DELETE_LIMIT);
                    if(deletedStaleRows) prevRunFinishTime = Instant.now();
                    else System.out.println("Failed to delete stale rows in shard " + shardId + " - will keep retrying");
                }
                else{
                    // Sleep 30 seconds
                    Thread.sleep(30000);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

}