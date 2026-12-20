"""Headless wire test. Uses synthetic inventory and terrain, never game files or player accounts."""
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

# Minimal intermediary-shaped test doubles. Each is public in its own source file.
API = {
    "310": """implements Executor {
    public static final class_310 instance = new class_310();
    public static class_310 method_1551() {return instance;}
    public class_1657 field_1724 = new class_1657();
    public class_638 field_1687 = new class_638();
    public Object field_1755;
    public class_636 field_1761 = new class_636();
    public Object method_1576(){return null;}
    public Object method_1558(){return null;}
    public BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
    public void execute(Runnable action){queue.add(action);}
}""",
    "1657": """extends class_1297 {
    public class_1703 field_7498 = new class_1703(), field_7512 = field_7498;
    public class_1661 method_31548(){return new class_1661();}
}""",
    "1297": """{
    public double method_23317(){return -4.75;}
    public double method_23318(){return 64;}
    public double method_23321(){return 33;}
    public float method_36454(){return 90;}
    public boolean method_7325(){return false;}
}""",
    "1661": "{public int field_7545=7;}",
    "1703": """{
    public List<class_1735> field_7761=Collections.nCopies(46,new class_1735());
    public int field_7763=12;
    public class_1799 method_34255(){return new class_1799(0);}
}""",
    "1713": "{public static class_1713 field_7790=new class_1713(), field_7794=new class_1713(), field_7795=new class_1713();}",
    "1714": "extends class_1703 {}",
    "1707": "extends class_1703 {public int method_17388(){return 3;}}",
    "1720": "extends class_1703 {}",
    "1735": "{public class_1799 method_7677(){return new class_1799(4);}}",
    "1799": """{
    int count;
    class_1799(int n){count=n;}
    public boolean method_7960(){return count==0;}
    public class_2561 method_7964(){return new class_2561();}
    public int method_7947(){return count;}
}""",
    "2561": '{public String getString(){return "Sample";}}',
    "636": """{
    public int calls;
    public void method_2906(int id,int slot,int button,class_1713 action,class_1657 player){
        if(id!=12 || slot!=9 || button!=0 || action!=class_1713.field_7794) throw new AssertionError();
        calls++;
    }
}""",
    "437": "{public void method_25419(){} public class_2561 method_25440(){return new class_2561();}}",
    "465": "extends class_437 { public Object method_17577(){return class_310.instance.field_1724.field_7512;}}",
    "1937": """extends class_4538 {
    public long method_8532(){return 30000;}
    public class_5321 method_27983(){return new class_5321("overworld");}
}""",
    "638": "extends class_1937 {}",
    "4538": """extends class_1922 {
    public class_6880 method_23753(class_2338 p){return new class_6880();}
    public Object method_8402(int x,int z,class_2806 status,boolean load){
        if(load) throw new AssertionError("requested new chunks");
        return x==-1 && z==2 ? new class_2791() : null;
    }
}""",
    "5321": """{String id; class_5321(String id){this.id=id;}
    public String method_29177(){return "minecraft:"+id;}}""",
    "6880": '{public Optional<class_5321> method_40230(){return Optional.of(new class_5321("plains"));}}',
    "2338": "{public static class class_2339 extends class_2338 {public class_2339 method_10103(int x,int y,int z){return this;}}}",
    "2806": "{public static class_2806 field_12803=new class_2806();}",
    "2902": "{public static class class_2903 { public static class_2903 field_13202=new class_2903(),field_13200=new class_2903();}}",
    "2791": "extends class_1922 {public int method_12005(class_2902.class_2903 type,int x,int z){return 62;}}",
    "1922": "{public class_2680 method_8320(class_2338 p){return new class_2680();}}",
    "2680": "{public class_3620 method_26205(class_1922 w,class_2338 p){return new class_3620();}}",
    "3620": "{public static class_3620 field_16008=new class_3620(),field_16019=new class_3620(); public int field_16011=0x447700;}",
    "5218": "{public static class_5218 field_24188=new class_5218();}",
    "642": "{public String field_3761;}",
}
TEST = """
import net.minecraft.*;
import java.nio.file.*;
import java.io.*;
import java.util.concurrent.*;
public class Probe {
    static class_310 client=class_310.instance;
    static Path root=Path.of(System.getProperty("biomeria.dualscreen.session"));
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void runTicks() throws Exception {
        for(int i=0;i<4;i++) {
            Runnable task=client.queue.poll(4,TimeUnit.SECONDS);
            check(task!=null);
            task.run();
        }
    }
    public static void main(String[] args) throws Exception {
        Files.createFile(root.resolve("visible"));
        Files.createFile(root.resolve("terrain-enabled"));
        runTicks();
        long generation;
        try(DataInputStream in=new DataInputStream(Files.newInputStream(root.resolve("snapshot")))){
            check(in.readInt()==0x50525336);
            generation=in.readLong();
            check(in.readBoolean() && in.readBoolean() && in.readByte()==0 && in.readInt()==7);
            check(in.readDouble()==-4.75 && in.readDouble()==64 && in.readDouble()==33);
            check(in.readUTF().isEmpty() && in.readInt()==0);
            for(int i=0;i<46;i++) check(in.readUTF().equals("Sample") && in.readInt()==4);
            check(in.readInt()==-1 && !in.readBoolean() && in.readUTF().isEmpty());
            check(in.readUnsignedShort()==47);
            for(int i=0;i<47;i++)in.readUTF();
            check(in.readInt()==0x48445531 && in.readFloat()==90 && in.readInt()==6000);
            check(in.readUTF().equals("minecraft:overworld") && in.readUTF().equals("minecraft:plains"));
            check(in.read()==-1);
        }
        try(DataInputStream in=new DataInputStream(Files.newInputStream(root.resolve("terrain-state")))){
            check(in.readInt()==0x50544d31);
            String scope=in.readUTF();
            check(Files.size(root.resolve("map/"+scope+"/-1_2.tile"))==1024);
        }
        Files.writeString(root.resolve("command-000000000001"),generation+" quick 9");
        runTicks();
        check(client.field_1761.calls==1);
        client.field_1724.field_7512=new class_1714();
        client.field_1755=new class_465();
        Files.writeString(root.resolve("command-000000000002"),generation+" quick 9");
        runTicks();
        check(client.field_1761.calls==1);
        try(DataInputStream in=new DataInputStream(Files.newInputStream(root.resolve("snapshot")))){
            in.readInt();
            check(in.readLong()!=generation && in.readBoolean() && in.readBoolean() && in.readByte()==1);
        }
        client.field_1724=null;
        client.field_1687=null;
        runTicks();
        check(Files.size(root.resolve("snapshot"))==13 && !Files.exists(root.resolve("terrain-state")));
        System.out.println("PASS: inventory, world HUD, map tile, action, stale command, table and disconnect");
    }
}
"""

def smoke(apk):
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp)
        agent = path / "portable.jar"
        with zipfile.ZipFile(apk) as package:
            agent.write_bytes(package.read("assets/dualscreen/biomeria-panel.jar"))
        for key, body in API.items():
            (path / ("class_" + key + ".java")).write_text(
                "package net.minecraft; import java.util.*; import java.util.concurrent.*; public class class_" + key + " " + body)
        (path / "MinecraftServer.java").write_text(
            "package net.minecraft.server; public class MinecraftServer { public java.nio.file.Path method_27050(net.minecraft.class_5218 p){return null;} }")
        (path / "Probe.java").write_text(TEST)
        subprocess.run(["javac", "-d", tmp, *map(str, path.glob("*.java"))], check=True)
        subprocess.run(["java", "-javaagent:" + str(agent), "-Dbiomeria.dualscreen.session=" + tmp,
                        "-Dbiomeria.map.directory=" + str(path/"map"), "-Dbiomeria.panel.version=1.21.4",
                        "-Dbiomeria.panel.namespace=intermediary", "-cp", tmp, "Probe"], check=True, timeout=20)


if __name__ == "__main__":
    smoke(sys.argv[1])
