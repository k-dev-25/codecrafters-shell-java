import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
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
            if (args.length == 0 || args[0].equals("~")) {
                currentDirectory = currentDirectory.resolve(homeDir).normalize();
            } else {
                Path targetPath = currentDirectory.resolve(args[0]).normalize();
                if (Files.isDirectory(targetPath)) {
                    currentDirectory = targetPath;
                } else {
                    System.out.println("cd: " + targetPath.toString() + ": No such file or directory");
                }
            }
        });

        builtins.put("jobs", args -> {
            if (args.length > 0) {
                try {
                    int targetId = Integer.parseInt(args[0]);
                    JobRegistry.printSingleJobAndReap(targetId);
                } catch (NumberFormatException e) {
                    System.out.println("jobs: invalid job id format");
                }
            } else {
                JobRegistry.printAllAndReap();
            }
        });
    }

    static class BackgroundJob {
        int id;
        long pid;
        String command;
        Process process;

        BackgroundJob(int id, Process process, String command) {
            this.id = id;
            this.pid = process.pid();
            this.command = command;
            this.process = process;
        }
    }

    static class JobRegistry {
        private static final List<BackgroundJob> activeJobs = new ArrayList<>();

        public static synchronized int addJob(Process process, String command) {
            int maxId = activeJobs.stream().mapToInt(j -> j.id).max().orElse(0);
            int id = maxId + 1;
            activeJobs.add(new BackgroundJob(id, process, command));
            return id;
        }

        public static synchronized List<String> reapDeadJobs() {
            List<String> doneMessages = new ArrayList<>();
            List<BackgroundJob> toRemove = new ArrayList<>();
            int size = activeJobs.size();

            for (int i = 0; i < size; i++) {
                BackgroundJob job = activeJobs.get(i);

                if (!job.process.isAlive()) {
                    String marker = " ";
                    if (i == size - 1) {
                        marker = "+";
                    } else if (i == size - 2) {
                        marker = "-";
                    }

                    String msg = String.format("[%d]%s  Done                 %s", job.id, marker, job.command);
                    doneMessages.add(msg);
                    toRemove.add(job);
                }
            }

            activeJobs.removeAll(toRemove);
            return doneMessages;
        }

        public static synchronized void printAllAndReap() {
            int size = activeJobs.size();
            List<BackgroundJob> toRemove = new ArrayList<>();

            for (int i = 0; i < size; i++) {
                BackgroundJob job = activeJobs.get(i);
                String marker = " ";

                if (i == size - 1) {
                    marker = "+";
                } else if (i == size - 2) {
                    marker = "-";
                }

                if (!job.process.isAlive()) {
                    System.out.printf("[%d]%s  Done                 %s\n", job.id, marker, job.command);
                    toRemove.add(job);
                } else {
                    System.out.printf("[%d]%s  Running                 %s &\n", job.id, marker, job.command);
                }
            }
            activeJobs.removeAll(toRemove);
        }

        public static synchronized void printSingleJobAndReap(int targetId) {
            int size = activeJobs.size();
            boolean found = false;
            BackgroundJob jobToRemove = null;

            for (int i = 0; i < size; i++) {
                BackgroundJob job = activeJobs.get(i);
                if (job.id == targetId) {
                    String marker = " ";

                    if (i == size - 1) {
                        marker = "+";
                    } else if (i == size - 2) {
                        marker = "-";
                    }

                    if (!job.process.isAlive()) {
                        System.out.printf("[%d]%s  Done                 %s\n", job.id, marker, job.command);
                        jobToRemove = job;
                    } else {
                        System.out.printf("[%d]%s  Running                 %s &\n", job.id, marker, job.command);
                    }
                    found = true;
                    break;
                }
            }

            if (jobToRemove != null) {
                activeJobs.remove(jobToRemove);
            }

            if (!found) {
                System.out.printf("jobs: %d: no such job\n", targetId);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {

            System.out.print("$ ");
            String inputLine = scanner.nextLine().trim();

            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            if (inputLine.isEmpty()) {
                for (String notice : JobRegistry.reapDeadJobs()) {
                    System.out.println(notice);
                }
                continue;
            }

            List<String> tokens = parseArguments(inputLine);
            if (tokens == null || tokens.isEmpty()) {
                continue;
            }
            if (tokens.contains("|")) {
                executePipeline(tokens);
                continue;
            }
            boolean isBackground = false;
            if (!tokens.isEmpty() && tokens.get(tokens.size() - 1).equals("&")) {
                isBackground = true;
                tokens.remove(tokens.size() - 1);
            }

            if (tokens.isEmpty()) {
                continue;
            }

            List<String> commandArgsList = new ArrayList<>();
            String redirectionType = null;
            String targetFileName = null;

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);

                if (token.equals(">") || token.equals("1>") || token.equals(">>") || token.equals("1>>") ||
                        token.equals("2>") || token.equals("2>>")) {
                    redirectionType = token;
                    if (i + 1 < tokens.size()) {
                        targetFileName = tokens.get(i + 1);
                    }
                    break;
                }
                commandArgsList.add(token);
            }

            if (commandArgsList.isEmpty()) {
                System.out.println("Invalid or empty command context.");
                continue;
            }

            String command = commandArgsList.get(0);
            String[] commandArgs = commandArgsList.subList(1, commandArgsList.size()).toArray(new String[0]);

            PrintStream fileOut = null;
            PrintStream fileErr = null;

            try {
                File targetFile = null;
                boolean append = false;
                boolean isStderr = false;

                if (redirectionType != null && targetFileName != null) {
                    targetFile = currentDirectory.resolve(targetFileName).normalize().toFile();
                    append = redirectionType.equals(">>") || redirectionType.equals("1>>")
                            || redirectionType.equals("2>>");
                    isStderr = redirectionType.startsWith("2");

                    if (targetFile.getParentFile() != null) {
                        targetFile.getParentFile().mkdirs();
                    }

                    if (isStderr) {
                        fileErr = new PrintStream(new FileOutputStream(targetFile, append));
                        System.setErr(fileErr);
                    } else {
                        fileOut = new PrintStream(new FileOutputStream(targetFile, append));
                        System.setOut(fileOut);
                    }
                }

                if (builtins.containsKey(command)) {
                    builtins.get(command).execute(commandArgs);
                } else if (locateExecutable(command) != null) {
                    runExecutable(command, commandArgs, targetFile, append, isStderr, isBackground);
                } else {
                    System.out.printf("%s: command not found\n", command);
                }

                if (!command.equals("jobs")) {
                    for (String notice : JobRegistry.reapDeadJobs()) {
                        System.out.println(notice);
                    }
                }
            } catch (IOException e) {
                originalErr.println("Redirection error: " + e.getMessage());
            } finally {
                if (fileOut != null) {
                    fileOut.flush();
                    fileOut.close();
                }
                if (fileErr != null) {
                    fileErr.flush();
                    fileErr.close();
                }
                System.setOut(originalOut);
                System.setErr(originalErr);
            }
        }
    }

    private static Path locateExecutable(String command) {
        String paths = System.getenv("PATH");
        if (paths == null)
            return null;
        String[] path = paths.split(File.pathSeparator);
        for (String dir : path) {
            Path fileToCheck = Paths.get(dir).resolve(command);
            if (Files.exists(fileToCheck) && Files.isExecutable(fileToCheck)) {
                return fileToCheck;
            }
        }
        return null;
    }

    private static void runExecutable(String command, String[] commandArgs, File targetFile, boolean append,
            boolean isStderr, boolean isBackground) {
        List<String> fullCommand = new ArrayList<>();
        fullCommand.add(command);
        Collections.addAll(fullCommand, commandArgs);

        ProcessBuilder pb = new ProcessBuilder(fullCommand);
        pb.directory(currentDirectory.toFile());

        if (targetFile != null) {
            if (isStderr) {
                if (append) {
                    pb.redirectError(ProcessBuilder.Redirect.appendTo(targetFile));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.to(targetFile));
                }
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            } else {
                if (append) {
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(targetFile));
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.to(targetFile));
                }
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

        try {
            Process process = pb.start();
            if (isBackground) {
                long pid = process.pid();
                int jobId = JobRegistry.addJob(process, String.join(" ", fullCommand));
                System.out.printf("[%d] %d\n", jobId, pid);
            } else {
                process.waitFor();
            }
        } catch (Exception e) {
            System.out.println("Failed to execute command: " + e.getMessage());
        }
    }

    private static List<List<String>> splitPipeline(List<String> tokens) {
        List<List<String>> pipeline = new ArrayList<>();
        List<String> current = new ArrayList<>();

        for (String token : tokens) {
            if (token.equals("|")) {
                pipeline.add(current);
                current = new ArrayList<>();
            } else {
                current.add(token);
            }
        }

        if (!current.isEmpty()) {
            pipeline.add(current);
        }

        return pipeline;
    }

    private static void executePipeline(List<String> tokens) {
        List<List<String>> pipeline = splitPipeline(tokens);

        boolean hasBuiltin = pipeline.stream()
                .anyMatch(cmd -> !cmd.isEmpty() &&
                        builtins.containsKey(cmd.get(0)));

        if (hasBuiltin) {
            executeBuiltinPipeline(tokens);
        } else {
            executeExternalPipeline(tokens);
        }
    }

    private static void executeBuiltinPipeline(List<String> tokens) {
        try {
            List<List<String>> pipeline = splitPipeline(tokens);

            List<Process> processes = new ArrayList<>();
            List<Thread> feeders = new ArrayList<>();

            java.io.InputStream previousOutput = null;

            for (int i = 0; i < pipeline.size(); i++) {

                List<String> commandParts = pipeline.get(i);

                if (commandParts.isEmpty()) {
                    return;
                }

                boolean isLast = i == pipeline.size() - 1;

                String command = commandParts.get(0);
                String[] args = commandParts.subList(1, commandParts.size())
                        .toArray(new String[0]);

                if (builtins.containsKey(command)) {

                    String output = builtinOutput(command, args);

                    if (isLast) {
                        System.out.print(output);
                    } else {
                        previousOutput = new java.io.ByteArrayInputStream(
                                output.getBytes());
                    }

                    continue;
                }

                if (locateExecutable(command) == null) {
                    System.out.printf("%s: command not found\n", command);
                    return;
                }

                ProcessBuilder pb = new ProcessBuilder(commandParts);
                pb.directory(currentDirectory.toFile());
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                if (isLast) {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                Process process = pb.start();
                processes.add(process);

                if (previousOutput != null) {
                    java.io.InputStream source = previousOutput;

                    Thread feeder = new Thread(() -> {
                        try {
                            source.transferTo(process.getOutputStream());
                            process.getOutputStream().close();
                        } catch (IOException ignored) {
                        }
                    });

                    feeder.start();
                    feeders.add(feeder);
                }

                if (!isLast) {
                    previousOutput = process.getInputStream();
                }
            }

            for (Process process : processes) {
                process.waitFor();
            }

            for (Thread feeder : feeders) {
                feeder.join();
            }

        } catch (Exception e) {
            System.out.println("Pipeline error: " + e.getMessage());
        }
    }

    private static void executeExternalPipeline(List<String> tokens) {
        try {
            List<List<String>> commands = splitPipeline(tokens);

            List<ProcessBuilder> builders = new ArrayList<>();

            for (int i = 0; i < commands.size(); i++) {
                List<String> command = commands.get(i);

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(currentDirectory.toFile());

                if (i == 0) {
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                }

                if (i == commands.size() - 1) {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                builders.add(pb);
            }

            List<Process> processes = ProcessBuilder.startPipeline(builders);

            for (Process p : processes) {
                p.waitFor();
            }

        } catch (Exception e) {
            System.out.println("Pipeline error: " + e.getMessage());
        }
    }

    private static List<String> parseArguments(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasContent = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\' && !inSingleQuotes) {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (inDoubleQuotes) {
                        if (next == '$' || next == '"' || next == '\\' || next == '\n') {
                            currentToken.append(next);
                            i++;
                        } else {
                            currentToken.append(c);
                        }
                    } else {
                        currentToken.append(next);
                        i++;
                        hasContent = true;
                    }
                } else {
                    currentToken.append(c);
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasContent = true;
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasContent = true;
            } else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (hasContent || currentToken.length() > 0) {
                    tokens.add(currentToken.toString());
                    currentToken.setLength(0);
                    hasContent = false;
                }
            } else if (c == '|' && !inSingleQuotes && !inDoubleQuotes) {
                if (hasContent || currentToken.length() > 0) {
                    tokens.add(currentToken.toString());
                    currentToken.setLength(0);
                    hasContent = false;
                }

                tokens.add("|");
            } else {
                currentToken.append(c);
            }
        }

        if (hasContent || currentToken.length() > 0) {
            tokens.add(currentToken.toString());
        }

        return tokens;
    }

    private static String builtinOutput(String command, String[] args) {

        switch (command) {
            case "echo":
                return String.join(" ", args) + "\n";

            case "pwd":
                return currentDirectory + "\n";

            case "type":
                if (args.length == 0)
                    return "";

                String target = args[0];

                if (builtins.containsKey(target)) {
                    return target + " is a shell builtin\n";
                }

                Path executable = locateExecutable(target);

                if (executable != null) {
                    return target + " is " + executable + "\n";
                }

                return target + ": not found\n";

            default:
                return "";
        }
    }
}
