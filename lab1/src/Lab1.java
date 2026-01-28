import java.util.concurrent.Semaphore;
import java.util.ArrayList;
import java.util.Map;

import static java.util.Map.entry;

import TSim.*;

public class Lab1 {
  public Lab1(int speed1, int speed2) {
    new Thread(new TrainBehaviour(1, speed1)).start();
    new Thread(new TrainBehaviour(2, speed2)).start();
  }
}

class TrainBehaviour implements Runnable {
  private static final Semaphore northStation  = new Semaphore(1);
  private static final Semaphore crossRoad = new Semaphore(1);
  private static final Semaphore northEntry = new Semaphore(1);
  private static final Semaphore northStrip = new Semaphore(1);
  private static final Semaphore overTake1 = new Semaphore(1);
  private static final Semaphore overTake2 = new Semaphore(1);
  private static final Semaphore southStrip = new Semaphore(1);
  private static final Semaphore southStation1 = new Semaphore(1);
  private static final Semaphore southStation2 = new Semaphore(1);
  
  public static class Track {
    static final ArrayList<Semaphore> sections = new ArrayList<>(9);
    static {
      sections.add(northStation);
      sections.add(crossRoad);
      sections.add(northEntry);
      sections.add(northStrip);
      sections.add(overTake1);
      sections.add(overTake2);
      sections.add(southStrip);
      sections.add(southStation1);
      sections.add(southStation2);
    }
    private int i;
    public Track(boolean startNorth) {
      this.i = startNorth? 0 : sections.size() - 1;
    }
    public Track next(boolean goingNorth) {
      if (goingNorth && this.i > 0) {
        this.i--;
      } else if (!goingNorth && this.i < sections.size() - 1) {
        this.i++;
      }
      return this;
    }

    public Semaphore getSection() { return sections.get(this.i); }
    public Semaphore getSection(boolean goingNorth, int ofs) {
      ofs = goingNorth? -ofs : ofs;
      return sections.get(this.i + ofs); }
  }

  private final int ID;
  private final int MAX_SPEED;
  private final TSimInterface TSIM_HANDLE = TSimInterface.getInstance();

  private boolean going_north;
  private Track track;

  public TrainBehaviour (int id, int speed) {
    this.ID = id;
    this.MAX_SPEED = Math.abs(speed);
    this.going_north = id == 2;
    this.track = new Track(!going_north);
  }


  @Override
  public void run() {
    try {
      Semaphore initial = track.getSection();
      initial.acquire();
      track.next(going_north); 
      System.out.print("[Train " + ID + "] First section acquired: ");
      debug(initial); System.out.println(". Accellerating..");
      accelerate();
      while (true) {
        SensorEvent se = TSIM_HANDLE.getSensor(ID);
        if (se.getStatus() == SensorEvent.INACTIVE)
          moveForwardAndRelease();
        else
          handleSensorEvent(se);
      }
    } catch (Exception e) {
      System.err.println("[Train " + ID + "] ERROR: " + e);
      e.printStackTrace();
    }
  }


  // The heavy lifting function (sry)
  private void handleSensorEvent(SensorEvent e) throws InterruptedException, CommandException {

    Point pos = new Point(e.getXpos(), e.getYpos());
    Semaphore currentSection = track.getSection(travelingNorth(), -1); // bit confusing
    Semaphore nextSection = track.getSection();
    Semaphore sectionAfter = track.getSection(travelingNorth(), 1);

    System.out.println("\n[Train " + ID + "] Sensor at " + pos + " - " +
    ((e.getStatus() == SensorEvent.ACTIVE) ? "ACTIVE" : "INACTIVE"));

    System.out.print("[Train " + ID + "] Current section: ");
    debug(currentSection); System.out.println();

    System.out.print("[Train " + ID + "] Next section: ");
    debug(nextSection); System.out.println();

    // Handle station entry
    if (nextSection == southStation1 || nextSection == northStation) {
      acquireSection(nextSection);
      track.next(travelingNorth());
      handleStation();
      return;
    }

    // Handle switch alignment
    if (nextSection == northStrip || nextSection == southStrip) {
      handleFork(pos, nextSection);
    }

    // Acquire the next section before entering
    acquireSection(sectionAfter);
  }

  private void moveForwardAndRelease() {
    System.out.print("[Train " + ID + "] Releasing section: ");
    debug(track.getSection()); System.out.println();

    track.getSection().release();
    track.next(travelingNorth()); // Move forward
  }


  // Acquire the next section, stopping if necessary
  private void acquireSection(Semaphore section) throws InterruptedException, CommandException {
    System.out.print("[Train " + ID + "] Trying to acquire section: ");
    debug(section); System.out.println();

    if (!section.tryAcquire()) {
      System.out.println("[Train " + ID + "] Section busy - stopping");
      stop();

      System.out.print("[Train " + ID + "] Waiting for section: ");
      debug(section); System.out.println();
      section.acquire();

      System.out.println("[Train " + ID + "] Section acquired, accelerating");
      accelerate();
    } else {
      System.out.println("[Train " + ID + "] Section acquired without waiting");
    }
  }


  private void handleFork(Point currentSensor, Semaphore next) throws CommandException {

    if (next != northStrip && next != southStrip) {
      System.out.print("[Train " + ID + ":ERROR] Unknown section. Could not identify switches for: ");
      debug(next); System.out.println();
      return;
    }

    int straightDirection;
    Point sw1; Point sw2;
    if (next == northStrip) {
      sw1 = travelingNorth()? TrainMap.SWITCH_3 : TrainMap.SWITCH_4;
      sw2 = travelingNorth()? TrainMap.SWITCH_4 : TrainMap.SWITCH_3;
      straightDirection = TSimInterface.SWITCH_RIGHT;
    }
    else {
      sw1 = travelingNorth()? TrainMap.SWITCH_1 : TrainMap.SWITCH_2;
      sw2 = travelingNorth()? TrainMap.SWITCH_2 : TrainMap.SWITCH_1;
      straightDirection = TSimInterface.SWITCH_LEFT;
    }

    System.out.println("[Train " + ID + "] Approaching strip with switches: " + sw1 + " and " + sw2);

    boolean alternateFirst = currentSensor.southOf(sw1);
    boolean alternateSecond = track.getSection(travelingNorth(), 3).availablePermits() == 0;

    int dir1 = straightDirection;
    int dir2 = straightDirection;
    if (alternateFirst)
      dir1 = (dir1 == TSimInterface.SWITCH_LEFT)? TSimInterface.SWITCH_RIGHT : TSimInterface.SWITCH_LEFT;
    if (alternateSecond)
      dir2 = (dir2 == TSimInterface.SWITCH_LEFT)? TSimInterface.SWITCH_RIGHT : TSimInterface.SWITCH_LEFT;

    String dirStr = (dir1 == TSimInterface.SWITCH_LEFT) ? "LEFT" : "RIGHT";
    System.out.println("[Train " + ID + "] Setting switch at " + sw1 + " to " + dirStr);
    TSIM_HANDLE.setSwitch(sw1.get_x(), sw1.get_y(), dir1);

    dirStr = (dir2 == TSimInterface.SWITCH_LEFT) ? "LEFT" : "RIGHT";
    System.out.println("[Train " + ID + "] Setting switch at " + sw2 + " to " + dirStr);
    TSIM_HANDLE.setSwitch(sw2.get_x(), sw2.get_y(), dir2);

  }

  private void handleStation() throws InterruptedException, CommandException{
    System.out.print("[Train " + ID + "] Approaching station: ");
    debug(track.getSection());
    System.out.println();
    Thread.sleep(500);
    System.out.println("[Train " + ID + "] At station, waiting and reversing.");
    waitAndReverse(2000);
  }



  private void waitAndReverse(int ms) throws InterruptedException, CommandException {
    this.stop();
    Thread.sleep(ms + (20 * this.MAX_SPEED));
    this.reverse();}

  private void reverse() throws CommandException {
    this.going_north = !this.going_north;
    this.setVelocity(-this.MAX_SPEED);}

  private void accelerate() throws CommandException {
    System.out.println("[Train " + ID + "] Accelerating to max speed ");
    this.setVelocity(this.MAX_SPEED);}

  private void stop() throws CommandException {
    System.out.println("[Train " + ID + "] Stopping");
    this.setVelocity(0);}

  private void setVelocity(int velocity) throws CommandException {
    this.TSIM_HANDLE.setSpeed(this.ID, velocity);}


  private boolean travelingNorth() {
    return this.going_north;
  }


  // TEMPORARY FOR DEBUGGING
  public static void debug(Object o) {
    if (o instanceof Semaphore) {
      if (northStation == o) System.out.print("northStation");
      else if (crossRoad == o) System.out.print("crossRoad");
      else if (northEntry == o) System.out.print("northEntry");
      else if (northStrip == o) System.out.print("northStrip");
      else if (overTake1 == o) System.out.print("overTake1");
      else if (overTake2 == o) System.out.print("overTake2");
      else if (southStrip == o) System.out.print("southStrip");
      else if (southStation1 == o) System.out.print("southStation1");
      else if (southStation2 == o) System.out.print("southStation2");
    }
    else if (o instanceof Point) {
      if (TrainMap.switchToDefault.containsKey((Point)o)) System.out.println("Switch" + (Point)o);
      else if (TrainMap.sensorToSwitch.containsKey((Point)o)) System.out.print("ForkSensor" + (Point)o);
      else System.out.print("Point" + (Point)o);
    }
 }

}


class TrainMap {

  // Switch positions
  static final Point SWITCH_1 = new Point(3, 11);
  static final Point SWITCH_2 = new Point(4, 9);
  static final Point SWITCH_3 = new Point(15, 9);
  static final Point SWITCH_4 = new Point(17, 7);

  static final Map<Point, Integer> switchToDefault = Map.ofEntries(
    entry(SWITCH_1, TSimInterface.SWITCH_RIGHT),
    entry(SWITCH_2, TSimInterface.SWITCH_LEFT),
    entry(SWITCH_3, TSimInterface.SWITCH_RIGHT),
    entry(SWITCH_4, TSimInterface.SWITCH_LEFT)
  );

  // Switch sensors (for debug output)
  static final Point SENSOR_9  = new Point(3, 12);
  static final Point SENSOR_10 = new Point(4, 11);
  static final Point SENSOR_11 = new Point(5, 9);
  static final Point SENSOR_12 = new Point(4, 10);
  static final Point SENSOR_13 = new Point(14, 9);
  static final Point SENSOR_14 = new Point(15, 10);
  static final Point SENSOR_15 = new Point(16, 7);
  static final Point SENSOR_16 = new Point(17, 8);

  static final Map<Point, Point> sensorToSwitch = Map.ofEntries(
    entry(SENSOR_9, SWITCH_1),
    entry(SENSOR_10, SWITCH_1),
    entry(SENSOR_11, SWITCH_2),
    entry(SENSOR_12, SWITCH_2),
    entry(SENSOR_13, SWITCH_3),
    entry(SENSOR_14, SWITCH_3),
    entry(SENSOR_15, SWITCH_4),
    entry(SENSOR_16, SWITCH_4)
  );
}

// Helper class for Map
record Point(int x, int y) {
  @Override
  public String toString() { return "(" + x + "," + y + ")"; }
  public int get_y() { return this.y; }
  public int get_x() { return this.x; }
  public boolean southOf(Point other) { return y < other.y; }
}
