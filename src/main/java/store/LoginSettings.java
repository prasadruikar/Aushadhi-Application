package store;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

final class LoginSettings {
    static void configure() throws IOException {
        Console console=System.console();
        if(console==null)throw new IOException("Run Set-Login.cmd from a Windows terminal.");
        String user=console.readLine("Choose the application username [admin] ");
        if(user==null)return;
        user=user.isBlank()?"admin":user.strip();
        char[] first=console.readPassword("New application password (12 or more characters) ");
        char[] second=console.readPassword("Repeat password ");
        try {
            if(first==null || second==null || !Arrays.equals(first,second))
                throw new IllegalArgumentException("Passwords do not match. No changes made.");
            save(Path.of("application.properties"),user,new String(first));
            console.printf("Saved login settings. Sign in as %s after restarting Aushadhi.%n",user);
        } finally {
            if(first!=null)Arrays.fill(first,' ');
            if(second!=null)Arrays.fill(second,' ');
        }
    }

    static void save(Path path,String user,String password) throws IOException {
        if(!user.matches("[a-zA-Z0-9_.@-]{1,64}"))
            throw new IllegalArgumentException("Use 1-64 letters, digits, dot, @, dash or underscore in the username.");
        if(password.isBlank() || password.length()<12 || password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("Use at least 12 characters and at most 72 UTF-8 bytes.");
        Properties config=new Properties();
        if(Files.exists(path)){
            try(var in=Files.newInputStream(path)){config.load(in);}
        }
        config.setProperty("spring.security.user.name",user);
        config.setProperty("spring.security.user.password","{bcrypt}"+new BCryptPasswordEncoder(12).encode(password));
        Path temp=Files.createTempFile(path.toAbsolutePath().getParent(),"login-",".tmp");
        try {
            try(var out=Files.newOutputStream(temp)){
                config.store(out,"Local app login. Use Set-Login.cmd to change the password. Do not distribute.");
            }
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(temp);}
    }
}
