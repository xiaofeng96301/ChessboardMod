package com.chessboard.client.compat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** 只在初始化时解析一次签名。没有跨版本的 getter 直接调用，测试也无需启动客户端。 */
public final class MaterialInfoAdapter<M, S> {
    private static final String[] V261 = {"sprite", "layer", "itemRenderType", "tintIndex", "shade",
            "lightEmission", "ambientOcclusion"};
    private static final String[] V263 = {"sprite", "layer", "itemRenderType", "itemGlintRenderType",
            "itemGlintSpecialRenderType", "tintIndex", "shadeDirectionOverride", "lightEmission"};
    private record Plan<M>(Constructor<M> ctor, Method[] getters, Method ao) {}
    private final Plan<M> plan;
    private final Consumer<String> warning;
    private final AtomicBoolean warned = new AtomicBoolean();

    public MaterialInfoAdapter(Class<M> type, Class<S> spriteType, Consumer<String> warning) {
        this.warning = warning;
        Plan<M> resolved = null;
        try {
            resolved = resolve(type, spriteType);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn("unsupported " + type.getName(), e);
        }
        plan = resolved;
    }

    private static <M> Plan<M> resolve(Class<M> type, Class<?> spriteType) throws ReflectiveOperationException {
        // 新版本如果同时保留旧便利构造器，优先复制全部 glint 组件。
        String[] names;
        try {
            type.getMethod("itemGlintRenderType");
            names = V263;
        } catch (NoSuchMethodException older) {
            names = V261;
        }
        var components = type.getRecordComponents();
        if (components != null && components.length != names.length)
            throw new NoSuchMethodException("component count: " + components.length);
        Method[] methods = new Method[names.length];
        Class<?>[] signature = new Class<?>[names.length];
        for (int i = 0; i < names.length; i++) {
            String name = names[i];
            Method accessor = type.getMethod(name);
            Class<?> result = accessor.getReturnType();
            boolean valid = switch (name) {
                case "sprite" -> result == spriteType;
                case "tintIndex", "lightEmission" -> result == int.class;
                case "shade", "ambientOcclusion" -> result == boolean.class;
                default -> !result.isPrimitive();
            };
            if (!valid || Modifier.isStatic(accessor.getModifiers()) ||
                    (components != null && !components[i].getName().equals(name)))
                throw new NoSuchMethodException("unexpected material component " + i + ": " + accessor);
            methods[i] = accessor;
            signature[i] = result;
        }
        // 严格按照有序 getter 的真实返回类型匹配，不根据参数个数猜重载。
        return new Plan<>(type.getConstructor(signature), methods, names == V261 ? methods[6] : null);
    }

    /** null 表示调用方保留原面，绝不把新 UV 与旧贴图混用。 */
    public M withSprite(M material, S sprite) {
        if (plan == null) return null;
        try {
            Object[] args = new Object[plan.getters.length];
            args[0] = sprite;
            for (int i = 1; i < args.length; i++) args[i] = plan.getters[i].invoke(material);
            return plan.ctor.newInstance(args);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn("copy", e);
            return null;
        }
    }

    public boolean ambientOcclusion(M material) {
        if (plan == null || plan.ao == null) return true;
        try {
            return (boolean) plan.ao.invoke(material);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn("ambientOcclusion", e);
            return true;
        }
    }

    private void warn(String stage, Throwable error) {
        if (warned.compareAndSet(false, true)) warning.accept(stage + ": " + error);
    }
}
