package dev.nexus.registry;
public class RegistryFailure extends RuntimeException {
 public final int status; public final String code;
 public RegistryFailure(int status,String code,String message){super(message);this.status=status;this.code=code;}
}
