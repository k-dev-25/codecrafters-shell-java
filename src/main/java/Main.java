import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        while (true) {
            System.out.print("$ ");
            String command = scanner.next();
            if (command.equals("echo")) {
                String input = scanner.nextLine().trim();
                System.out.println(input);
            } else if (command.equals("exit")) {
                break;
            } else if (command.equals("type")) {
                String input = scanner.next().trim();
                if (input.equals("echo") ||
                        input.equals("exit") ||
                        input.equals("type")) {
                    System.out.printf("%s is a shell builtin\n", input);
                } else {
                    System.out.printf("%s: not found\n", input);
                }
            } else {
                System.out.printf("%s: command not found\n", command);
            }
        }
        scanner.close();
    }
}
