import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        while (true) {
            System.out.print("$ ");
            String command = scanner.next();
            String commandPath = locateExecutable(command);
            if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            } else if (command.equals("echo")) {
                String input = scanner.nextLine().trim();
                System.out.println(input);
            } else if (command.equals("exit")) {
                break;
            } else if (command.equals("type")) {
                String input = scanner.next().trim();
                String fullPath = locateExecutable(input);
                if (input.equals("echo") ||
                        input.equals("exit") ||
                        input.equals("type") ||
                        input.equals("pwd")) {
                    System.out.printf("%s is a shell builtin\n", input);
                } else if (!fullPath.isEmpty()) {
                    System.out.println(input + " is " + fullPath);
                } else {
                    System.out.printf("%s: not found\n", input);
                }
            } else if (!commandPath.isEmpty()) {
                String[] commandArgs = scanner.nextLine().trim().split(" ");
                List<String> fullCommand = new ArrayList<>();
                fullCommand.add(command);
                Collections.addAll(fullCommand, commandArgs);
                ProcessBuilder pb = new ProcessBuilder(fullCommand);
                pb.inheritIO();
                try {
                    Process process = pb.start();
                    process.waitFor();
                } catch (Exception e) {
                    System.out.println("Failed to execute command: " + e.getMessage());
                }

            } else {
                System.out.printf("%s: command not found\n", command);
            }
        }
        scanner.close();
    }

    public static String locateExecutable(String command) {
        String paths = System.getenv("PATH");
        String[] path = paths.split(File.pathSeparator);
        String fullPath = "";
        for (String dir : path) {
            File file = new File(dir, command);
            if (file.exists() && file.canExecute()) {
                fullPath = file.getAbsolutePath();
                break;
            }
        }
        return fullPath;
    }
}
