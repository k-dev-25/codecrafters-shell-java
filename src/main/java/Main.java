import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        System.out.print("$ ");
        Scanner scanner = new Scanner(System.in);
        String command = scanner.next();
        System.out.printf("%s: command not found\n", command);
        scanner.close();
    }
}
