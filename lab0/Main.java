public class Main {
    public static void main(String[] args) {
        Runnable task = () -> {
            for (int i = 0; i < 4; i++) {
                System.out.println(String.valueOf(i) + ". Hello from " + Thread.currentThread().getName());
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) { System.out.println("[ERROR] Could not let \'" + Thread.currentThread().getName() + "\' sleep."); }
            }
        };

        Thread t1 = new Thread(task);
        Thread t2 = new Thread(task);
        
        System.out.println("Starting threads..");
        t1.start();
        System.out.println("First tread started.");
        t2.start();
        System.out.println("Second tread started.");

        System.out.println("Hello from " + Thread.currentThread().getName());
    }
}