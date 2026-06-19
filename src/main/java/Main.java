import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class Main {

    interface CommandHandler {
        void execute(String[] args);
    }

    private static final Map<String, CommandHandler> builtins = new HashMap<>();
    private static Scanner scanner = new Scanner(System.in);
    private static Path currentDirectory = Paths.get(".").toAbsolutePath().normalize();
    private static String homeDir = System.getenv("HOME");

    static {
        builtins.put("exit", args -> {
            scanner.close();
            System.exit(0);
        });

        builtins.put("pwd", args -> {
            System.out.println(currentDirectory);
        });

        builtins.put("echo", args -> {
            System.out.println(String.join(" ", args));
        });
        builtins.put("type", args -> {
            if (args.length == 0) {
                return;
            }

            String target = args[0];

            if (builtins.containsKey(target)) {
                System.out.println(target + " is a shell builtin");
            } else {
                Path externalPath = locateExecutable(target);
                if (externalPath != null) {
                    System.out.println(target + " is " + externalPath);
                } else {
                    System.out.println(target + ": not found");
                }
            }
        });
        builtins.put("cd", args -> {
            if(args.length == 0 || args[0].equals("~")){
                currentDirectory = currentDirectory.resolve(homeDir).normalize();
            } else {
                Path targetPath = currentDirectory.resolve(args[0]).normalize();
                if(Files.isDirectory(targetPath)){
                    currentDirectory = currentDirectory.resolve(targetPath).normalize();
                } else {
                    System.out.println("cd: "+ targetPath.toString() +": No such file or directory");
                }
            }

        });
    }

    public static void main(String[] args) throws Exception {

        while (true) {
            System.out.print("$ ");
            String inputLine = scanner.nextLine();
            String[] commandsArray = inputLine.trim().split(" ");
            if (commandsArray.length > 0 && !commandsArray[0].isEmpty()) {
                String command = commandsArray[0];

                String[] commandArgs = java.util.Arrays.copyOfRange(commandsArray, 1, commandsArray.length);

                if (builtins.containsKey(command)) {
                    builtins.get(command).execute(commandArgs);
                } else if (locateExecutable(command) != null) {
                    runExecutable(command, commandArgs);
                } else {
                    System.out.printf("%s: command not found\n", commandsArray[0]);
                }
            }
        }
    }

    public static Path locateExecutable(String command) {
        String paths = System.getenv("PATH");
        String[] path = paths.split(File.pathSeparator);
        Path fullPath = null;
        for (String dir : path) {
            Path fileToCheck = Paths.get(dir).resolve(command);
            if (Files.exists(fileToCheck) && Files.isExecutable(fileToCheck)) {
                fullPath = fileToCheck;
                break;
            }
        }
        return fullPath;
    }

    public static void runExecutable(String command, String[] commandArgs) {
        List<String> fullCommand = new ArrayList<>();
        fullCommand.add(command);
        Collections.addAll(fullCommand, commandArgs);
        ProcessBuilder pb = new ProcessBuilder(fullCommand);
        pb.directory(currentDirectory.toFile());
        pb.inheritIO();
        try {
            Process process = pb.start();
            process.waitFor();
        } catch (Exception e) {
            System.out.println("Failed to execute command: " + e.getMessage());
        }
    }
}
