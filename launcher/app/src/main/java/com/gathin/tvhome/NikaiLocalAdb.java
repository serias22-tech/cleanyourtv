package com.gathin.tvhome;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

final class NikaiLocalAdb {
    private static final int CNXN=0x4e584e43, AUTH=0x48545541, OPEN=0x4e45504f,
            OKAY=0x59414b4f, WRTE=0x45545257, CLSE=0x45534c43;
    private static final int LIMIT=65536, LOCAL=1;
    static final class AuthRequired extends IOException { private static final long serialVersionUID=1L; }
    private NikaiLocalAdb() {}
    private static byte[] ascii(String s) { return s.getBytes(StandardCharsets.US_ASCII); }
    private static int checksum(byte[] b) { int sum=0; for(byte v:b) sum+=v&255; return sum; }
    private static void send(OutputStream out,int cmd,int a,int b,byte[] payload) throws IOException {
        ByteBuffer h=ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        h.putInt(cmd).putInt(a).putInt(b).putInt(payload.length).putInt(checksum(payload)).putInt(~cmd);
        out.write(h.array()); out.write(payload); out.flush();
    }
    private static final class Packet {
        int cmd,a,b; byte[] data;
    }
    private static Packet receive(DataInputStream in) throws IOException {
        byte[] header=new byte[24]; in.readFully(header);
        ByteBuffer h=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        Packet p=new Packet(); p.cmd=h.getInt(); p.a=h.getInt(); p.b=h.getInt();
        int len=h.getInt(), sum=h.getInt(), magic=h.getInt();
        if(magic!=~p.cmd || len<0 || len>LIMIT) throw new IOException("Invalid packet header");
        p.data=new byte[len]; in.readFully(p.data);
        if(checksum(p.data)!=sum) throw new IOException("Checksum mismatch");
        return p;
    }
    static String run(String command) throws IOException {
        try(Socket sock=new Socket()) {
            sock.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}),5555),3000);
            sock.setSoTimeout(4000);
            return exchange(new DataInputStream(sock.getInputStream()),sock.getOutputStream(),command);
        }
    }
    // No arbitrary command interface. No auth bypass; stop if authentication is required.
    static String exchange(DataInputStream in,OutputStream out,String command) throws IOException {
        send(out,CNXN,0x01000000,4096,ascii("host::\0"));
        Packet p=receive(in);
        if(p.cmd==AUTH) throw new AuthRequired();
        if(p.cmd!=CNXN) throw new IOException("Expected CNXN");
        send(out,OPEN,LOCAL,0,ascii("shell:"+command+"\0"));
        p=receive(in);
        if(p.cmd==CLSE) throw new IOException("Shell rejected");
        if(p.cmd!=OKAY || p.b!=LOCAL || p.a==0) throw new IOException("Expected stream OKAY");
        int remote=p.a;
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        long deadline=System.nanoTime()+8_000_000_000L;
        for(int i=0;i<64 && System.nanoTime()<deadline;i++){
            p=receive(in);
            if(p.a!=remote || p.b!=LOCAL) throw new IOException("Unexpected stream ID");
            if(p.cmd==WRTE){
                if(result.size()+p.data.length>8192) throw new IOException("Output limit");
                result.write(p.data);
                send(out,OKAY,LOCAL,remote,new byte[0]);
            } else if(p.cmd==CLSE){
                send(out,CLSE,LOCAL,remote,new byte[0]);
                String s=new String(result.toByteArray(),StandardCharsets.UTF_8).trim();
                return s;
            } else throw new IOException("Unexpected stream packet");
        }
        throw new IOException("Stream limit");
    }
}
