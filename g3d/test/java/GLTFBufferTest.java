package org.mini.g3d.animation.gltf2.loader.data;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;

/** Headless regression for GLB bin slices and out-of-order glTF attributes. */
public final class GLTFBufferTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void expectUnderflow(GLTFBufferView view, int offset, int length) {
        try {
            view.getData(offset, length);
            throw new AssertionError();
        } catch (BufferUnderflowException expected) {
        }
    }

    public static void main(String[] args) {
        GLTF model = new GLTF();
        ByteBuffer parent = ByteBuffer.allocate(48);
        parent.position(8);
        ByteBuffer bin = parent.slice();
        bin.limit(32);
        bin.position(5).mark().position(32);
        model.setBin(bin);

        GLTFBuffer buffer = new GLTFBuffer();
        buffer.gltf = model;
        buffer.setByteLength(32);
        model.setBuffers(Collections.singletonList(buffer));
        GLTFBufferView view = new GLTFBufferView();
        view.gltf = model;
        view.setBuffer(0);
        view.setByteOffset(4);
        view.setByteLength(28);
        model.applyLookupMap();

        ByteBuffer a = view.getData(0, 4);
        check(a.arrayOffset() == 12 && a.position() == 0 && a.limit() == 4 && a.capacity() == 4);
        check(a.order() == ByteOrder.LITTLE_ENDIAN && a.array() == parent.array());
        a.putInt(0x12345678);
        ByteBuffer b = view.getData(24, 4);
        check(b.arrayOffset() == 36 && b.position() == 0 && b.capacity() == 4);
        check(view.getData(0, 4).getInt() == 0x12345678 && parent.get(12) == 0x78);
        check(view.getData(28, 0).remaining() == 0);
        check(bin.position() == 32 && bin.limit() == 32 && bin.order() == ByteOrder.BIG_ENDIAN);
        bin.reset();
        check(bin.position() == 5);
        expectUnderflow(view, -1, 1);
        expectUnderflow(view, 0, -1);
        expectUnderflow(view, 28, 1);
        expectUnderflow(view, 1, Integer.MAX_VALUE);
        view.setByteOffset(Integer.MAX_VALUE);
        expectUnderflow(view, 1, 1);
        view.setByteOffset(4);
        bin.limit(31);
        expectUnderflow(view, 24, 4);
        check(bin.position() == 5 && bin.limit() == 31);
        System.out.println("GLTF_BUFFER_OK");
    }
}
