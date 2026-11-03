package org.tv.douyin.playerlab;

/** Real slot gate, no Android shadows and no fake hardware claims. */
public final class FrameGateTest {
    private static int checks;
    private static void check(boolean value) { checks++;if(!value)throw new AssertionError("check "+checks); }
    public static void main(String[] args) {
        FrameGate gate=new FrameGate();check(!gate.ready());gate.decoded();check(!gate.ready());
        check(!gate.texture(0));check(!gate.texture(-1));check(gate.texture(100));check(gate.ready());
        check(gate.frame()==1);check(!gate.texture(100));check(!gate.texture(99));check(gate.frame()==1);
        check(gate.texture(101));check(gate.frame()==2);check(gate.timestamp()==101);
        gate.close();check(!gate.ready());check(!gate.texture(102));gate.decoded();check(!gate.ready());
        FrameGate reversed=new FrameGate();check(reversed.texture(200));check(!reversed.ready());
        reversed.decoded();check(reversed.ready());
        FrameGate replaced=new FrameGate();check(!replaced.ready());check(replaced.frame()==0);
        System.out.println("FrameGate: "+checks+" checks passed (logic only; no decoder execution)");
    }
}
