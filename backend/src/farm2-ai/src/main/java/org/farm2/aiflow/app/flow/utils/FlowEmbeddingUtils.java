package org.farm2.aiflow.app.flow.utils;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class FlowEmbeddingUtils {
    /**
     * 将 float[] 转换为 byte[]
     * 使用大端序 (BigEndian)
     */
    public static byte[] convertFloatArrayToByteArray(float[] floatArray) {
        if (floatArray == null || floatArray.length == 0) {
            return new byte[0];
        }
        // 1个 float = 4 bytes
        ByteBuffer buffer = ByteBuffer.allocate(floatArray.length * 4);
        buffer.order(ByteOrder.BIG_ENDIAN);
        for (float f : floatArray) {
            buffer.putFloat(f);
        }
        return buffer.array();
    }

    /**
     * 将 byte[] 还原为 float[]
     * 必须使用与写入时一致的字节序 (BigEndian)
     */
    public static float[] convertByteArrayToFloatArray(byte[] embedding) {
        // 1. 空值检查
        if (embedding == null || embedding.length == 0) {
            return new float[0];
        }

        // 2. 校验长度：float 占 4 字节，总长度必须是 4 的倍数
        if (embedding.length % 4 != 0) {
            throw new IllegalArgumentException("无效的向量字节数组长度: " + embedding.length + " (必须是 4 的倍数)");
        }

        // 3. 包装字节数组
        ByteBuffer buffer = ByteBuffer.wrap(embedding);
        // 【关键】必须与写入时的 order 保持一致
        buffer.order(ByteOrder.BIG_ENDIAN);

        // 4. 计算 float 个数并创建结果数组
        int floatCount = embedding.length / 4;
        float[] result = new float[floatCount];

        // 5. 逐个读取
        for (int i = 0; i < floatCount; i++) {
            result[i] = buffer.getFloat();
        }

        return result;
    }
}
