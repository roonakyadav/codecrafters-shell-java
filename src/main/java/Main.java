import java.util.Scanner;
import java.io.File;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = sc.nextLine();

            if (input.equals("exit")) {
                break;

            } else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));

            } else if (input.equals("type echo")) {
                System.out.println("echo is a shell builtin");

            } else if (input.equals("type exit")) {
                System.out.println("exit is a shell builtin");

            } else if (input.equals("type type")) {
                System.out.println("type is a shell builtin");

            } else if (input.startsWith("type ")) {

                String command = input.substring(5);

                String path = System.getenv("PATH");
                String[] dirs = path.split(File.pathSeparator);

                boolean found = false;

                for (int i = 0; i < dirs.length; i++) {
                    File file = new File(dirs[i], command);

                    if (file.exists() && file.canExecute()) {
                        System.out.println(command + " is " + file.getAbsolutePath());
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    System.out.println(command + ": not found");
                }

            } else {

                // Split input into command + arguments
                String[] parts = input.split(" ");
                String command = parts[0];

                String path = System.getenv("PATH");
                String[] dirs = path.split(File.pathSeparator);

                File executable = null;

                // Search PATH for executable
                for (int i = 0; i < dirs.length; i++) {
                    File file = new File(dirs[i], command);

                    if (file.exists() && file.canExecute()) {
                        executable = file;
                        break;
                    }
                }

                if (executable != null) {

                    // Replace command name with full path
                    parts[0] = executable.getAbsolutePath();

                    ProcessBuilder pb = new ProcessBuilder(parts);

                    // Show program output directly in shell
                    pb.inheritIO();

                    Process p = pb.start();
                    p.waitFor();

                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }

        sc.close();
    }
}