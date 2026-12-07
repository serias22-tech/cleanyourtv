package com.gathin.tvhome;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

public class NikaiLocalAdbTest {
    private static byte[] packet(int c,int a,int b,String s) throws IOException {
        byte[] data=s.getBytes(StandardCharsets.US_ASCII);
        int sum=0; for(byte v:data) sum+=v&255;
        ByteBuffer h=ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        h.putInt(c).putInt(a).putInt(b).putInt(data.length).putInt(sum).putInt(~c);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        bytes.write(h.array()); bytes.write(data); return bytes.toByteArray();
    }
    @Test public void authStopsBeforeAnyShellCommand() throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try {
            NikaiLocalAdb.exchange(new DataInputStream(new ByteArrayInputStream(
                packet(0x48545541,1,0,"token"))),out,"id");
            fail("Expected authentication refusal");
        } catch(NikaiLocalAdb.AuthRequired expected) {
            assertEquals(31,out.size());
        }
    }
    @Test public void completesOnlyOnClosedMatchingStream() throws Exception {
        ByteArrayOutputStream in=new ByteArrayOutputStream();
        in.write(packet(0x4e584e43,0x01000000,4096,"device::\0"));
        in.write(packet(0x59414b4f,7,1,""));
        in.write(packet(0x45545257,7,1,"NIKAI_ROOT\nNIKAI_DONE\n"));
        in.write(packet(0x45534c43,7,1,""));
        String result=NikaiLocalAdb.exchange(new DataInputStream(new ByteArrayInputStream(in.toByteArray())),
             new ByteArrayOutputStream(),"id");
        assertEquals("NIKAI_ROOT\nNIKAI_DONE",result);
    }
}
