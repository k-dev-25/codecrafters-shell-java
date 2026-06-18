import java.io.File;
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
                String paths = System.getenv("PATH");
                String[] path = paths.split(File.pathSeparator);
                Boolean commandExists = false;
                String fullPath = "";
                for (String dir : path) {
                    File file = new File(dir, input);
                    if (file.exists() && file.canExecute()) {
                        fullPath = file.getAbsolutePath();
                        commandExists = true;
                        break;
                    }
                }
                if (input.equals("echo") ||
                        input.equals("exit") ||
                        input.equals("type")) {
                    System.out.printf("%s is a shell builtin\n", input);
                } else if (commandExists) {
                    System.out.println(input + " is " + fullPath);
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
