import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        while (true) {
            System.out.print("$ ");
            String command = scanner.next();
            if(command.equals("exit")){
                break;
            }
            System.out.printf("%s: command not found\n", command);
        }
        scanner.close();
    }
}
