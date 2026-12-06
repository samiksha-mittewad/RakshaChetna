package com.rakshachetna.app.ai.detection;

import android.content.res.AssetManager;
import com.google.ai.edge.litert.CompiledModel;
import com.google.ai.edge.litert.Environment;
import com.google.ai.edge.litert.LiteRtException;
import com.google.ai.edge.litert.TensorBuffer;
import java.util.Collections;
import java.util.List;

/** Owns the LiteRT native model and buffers on the microphone worker thread. */
final class YamnetRuntime implements AutoCloseable {
    private static Environment sharedEnvironment;

    private static synchronized Environment environment() throws LiteRtException {
        if (sharedEnvironment == null) {
            sharedEnvironment = Environment.Companion.create();
        }
        return sharedEnvironment;
    }

    private final CompiledModel model;
    private List<TensorBuffer> inputs = Collections.emptyList();
    private List<TensorBuffer> outputs = Collections.emptyList();

    YamnetRuntime(AssetManager assets) throws LiteRtException {
        model = CompiledModel.create(assets, "yamnet.tflite", CompiledModel.Options.getCPU(), environment());
        try {
            inputs = model.createInputBuffers();
            outputs = model.createOutputBuffers();
            if (inputs.size() != 1 || outputs.size() != 1) {
                throw new IllegalStateException("Unexpected YAMNet tensor count");
            }
        } catch (LiteRtException | RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    float[] run(float[] samples, float[] silence) throws LiteRtException {
        TensorBuffer input = inputs.get(0);
        try {
            input.writeFloat(samples);
            model.run(inputs, outputs);
            return outputs.get(0).readFloat();
        } finally {
            input.writeFloat(silence);
        }
    }

    @Override
    public void close() {
        try {
            inputs.forEach(TensorBuffer::close);
            outputs.forEach(TensorBuffer::close);
        } finally {
            model.close();
        }
    }
}
