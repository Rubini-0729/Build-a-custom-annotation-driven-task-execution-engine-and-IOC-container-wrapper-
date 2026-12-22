package com.assessment.engine.ioc;

import com.assessment.engine.annotation.BeanScope;
import com.assessment.engine.annotation.DestroyMethod;
import com.assessment.engine.annotation.InitMethod;
import com.assessment.engine.annotation.Inject;
import com.assessment.engine.annotation.ManagedBean;
import com.assessment.engine.annotation.QualifierName;
import com.assessment.engine.annotation.TaskComponent;

import java.beans.Introspector;
import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Pure Core Java reflection-based IoC Container implementing {@link ContainerWrapper}.
 *
 * <p>Features:</p>
 * <ul>
 *     <li>Package scanning for {@link ManagedBean} and {@link TaskComponent} classes</li>
 *     <li>Constructor, field, and setter dependency injection via {@link Inject}</li>
 *     <li>Disambiguation via {@link QualifierName}</li>
 *     <li>{@link BeanScope#SINGLETON} and {@link BeanScope#PROTOTYPE} scopes</li>
 *     <li>Circular dependency detection with descriptive cycle chain</li>
 *     <li>{@link InitMethod} and {@link DestroyMethod} lifecycle callbacks</li>
 * </ul>
 */
public class CustomIoCContainer implements ContainerWrapper {

    private final Map<String, BeanDefinition> beanDefinitions = new ConcurrentHashMap<>();
    private final Map<String, Object> singletonObjects = new ConcurrentHashMap<>();
    private final ThreadLocal<Set<String>> beansInCreation = ThreadLocal.withInitial(LinkedHashSet::new);
    private volatile boolean closed = false;

    public CustomIoCContainer(String... basePackages) {
        if (basePackages != null && basePackages.length > 0) {
            scan(basePackages);
        }
    }

    /**
     * Scans the provided base packages and registers all classes annotated with
     * {@link ManagedBean} or {@link TaskComponent}.
     */
    public final CustomIoCContainer scan(String... basePackages) {
        ensureOpen();
        if (basePackages == null) {
            return this;
        }
        for (String pkg : basePackages) {
            if (pkg == null || pkg.isBlank()) {
                continue;
            }
            for (Class<?> candidate : findClasses(pkg.trim())) {
                if (candidate.isAnnotationPresent(ManagedBean.class)
                        || candidate.isAnnotationPresent(TaskComponent.class)) {
                    registerBean(candidate);
                }
            }
        }
        return this;
    }

    /**
     * Eagerly instantiates all registered singleton beans so DI and lifecycle errors surface early.
     */
    public CustomIoCContainer initializeSingletons() {
        ensureOpen();
        List<BeanDefinition> defs = new ArrayList<>(beanDefinitions.values());
        for (BeanDefinition def : defs) {
            if (def.isSingleton()) {
                getBean(def.getBeanName(), def.getBeanClass());
            }
        }
        return this;
    }

    @Override
    public void registerBean(Class<?> beanClass) {
        ensureOpen();
        if (beanClass == null || beanClass.isInterface() || beanClass.isEnum() || beanClass.isAnnotation()) {
            throw new IoCException("Cannot register non-concrete type: " + beanClass);
        }
        String beanName = resolveBeanName(beanClass);
        BeanScope scope = resolveScope(beanClass);
        String qualifier = resolveQualifier(beanClass);

        BeanDefinition existing = beanDefinitions.get(beanName);
        if (existing != null && existing.getBeanClass().equals(beanClass)) {
            return;
        }
        if (existing != null) {
            throw new IoCException("Duplicate bean name '" + beanName + "' for "
                    + existing.getBeanClass().getName() + " and " + beanClass.getName());
        }
        beanDefinitions.put(beanName, new BeanDefinition(beanName, beanClass, scope, qualifier));
    }

    @Override
    public void registerSingleton(String name, Object instance) {
        ensureOpen();
        if (name == null || name.isBlank()) {
            throw new IoCException("Singleton bean name must not be blank");
        }
        if (instance == null) {
            throw new IoCException("Singleton instance for '" + name + "' must not be null");
        }
        String qualifier = resolveQualifier(instance.getClass());
        BeanDefinition def = new BeanDefinition(name, instance.getClass(), BeanScope.SINGLETON, qualifier);
        def.setSingletonInstance(instance);
        beanDefinitions.put(name, def);
        singletonObjects.put(name, instance);
    }

    @Override
    public <T> T getBean(Class<T> type) {
        ensureOpen();
        return resolveByType(type, null, true);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getBean(String name, Class<T> type) {
        ensureOpen();
        BeanDefinition def = beanDefinitions.get(name);
        if (def == null) {
            throw new IoCException("No bean named '" + name + "' is defined in CustomIoCContainer");
        }
        if (!type.isAssignableFrom(def.getBeanClass())) {
            throw new IoCException("Bean '" + name + "' of type " + def.getBeanClass().getName()
                    + " is not assignable to " + type.getName());
        }
        return (T) getOrCreateBean(def);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Map<String, T> getBeansOfType(Class<T> type) {
        ensureOpen();
        Map<String, T> result = new LinkedHashMap<>();
        for (BeanDefinition def : beanDefinitions.values()) {
            if (type.isAssignableFrom(def.getBeanClass())) {
                result.put(def.getBeanName(), (T) getOrCreateBean(def));
            }
        }
        return result;
    }

    @Override
    public Map<String, Object> getBeansWithAnnotation(Class<? extends Annotation> annotationType) {
        ensureOpen();
        Map<String, Object> result = new LinkedHashMap<>();
        for (BeanDefinition def : beanDefinitions.values()) {
            if (def.getBeanClass().isAnnotationPresent(annotationType)) {
                result.put(def.getBeanName(), getOrCreateBean(def));
            }
        }
        return result;
    }

    @Override
    public boolean containsBean(String name) {
        return beanDefinitions.containsKey(name);
    }

    @Override
    public Set<String> getBeanNames() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(beanDefinitions.keySet()));
    }

    @Override
    public List<String> getBeanDefinitionsSummary() {
        List<String> summary = new ArrayList<>();
        for (BeanDefinition def : beanDefinitions.values()) {
            summary.add(def.toString());
        }
        Collections.sort(summary);
        return summary;
    }

    @Override
    public String getContainerType() {
        return "CustomIoCContainer (Core Java Reflection DI)";
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (Map.Entry<String, Object> entry : singletonObjects.entrySet()) {
            invokeLifecycleMethods(entry.getValue(), DestroyMethod.class);
        }
        singletonObjects.clear();
        beanDefinitions.clear();
        beansInCreation.remove();
    }

    private Object getOrCreateBean(BeanDefinition def) {
        if (def.isSingleton()) {
            Object cached = singletonObjects.get(def.getBeanName());
            if (cached != null) {
                return cached;
            }
            synchronized (this) {
                cached = singletonObjects.get(def.getBeanName());
                if (cached != null) {
                    return cached;
                }
                Object created = createAndInitialize(def);
                def.setSingletonInstance(created);
                singletonObjects.put(def.getBeanName(), created);
                return created;
            }
        }
        return createAndInitialize(def);
    }

    private Object createAndInitialize(BeanDefinition def) {
        String name = def.getBeanName();
        Set<String> active = beansInCreation.get();
        if (active.contains(name)) {
            throw new IoCException("Circular dependency detected while creating bean '" + name
                    + "'. Creation chain: " + String.join(" -> ", active) + " -> " + name);
        }
        active.add(name);
        try {
            Object instance = instantiate(def.getBeanClass());
            injectFields(instance);
            injectMethods(instance);
            invokeLifecycleMethods(instance, InitMethod.class);
            return instance;
        } finally {
            active.remove(name);
        }
    }

    private Object instantiate(Class<?> beanClass) {
        Constructor<?>[] constructors = beanClass.getDeclaredConstructors();
        Constructor<?> chosen = null;

        for (Constructor<?> ctor : constructors) {
            if (ctor.isAnnotationPresent(Inject.class)) {
                if (chosen != null) {
                    throw new IoCException("Multiple @Inject constructors found on " + beanClass.getName());
                }
                chosen = ctor;
            }
        }

        if (chosen == null) {
            try {
                chosen = beanClass.getDeclaredConstructor();
            } catch (NoSuchMethodException e) {
                if (constructors.length == 1) {
                    chosen = constructors[0];
                } else {
                    throw new IoCException("No default or @Inject constructor found on " + beanClass.getName(), e);
                }
            }
        }

        try {
            chosen.setAccessible(true);
            Parameter[] params = chosen.getParameters();
            Object[] args = new Object[params.length];
            for (int i = 0; i < params.length; i++) {
                QualifierName qualifier = params[i].getAnnotation(QualifierName.class);
                args[i] = resolveByType(params[i].getType(), qualifier != null ? qualifier.value() : null, true);
            }
            return chosen.newInstance(args);
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            throw new IoCException("Failed to instantiate bean " + beanClass.getName(), e);
        }
    }

    private void injectFields(Object instance) {
        Class<?> current = instance.getClass();
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                Inject inject = field.getAnnotation(Inject.class);
                if (inject == null) {
                    continue;
                }
                QualifierName qualifier = field.getAnnotation(QualifierName.class);
                Object dependency = resolveByType(field.getType(), qualifier != null ? qualifier.value() : null, inject.required());
                if (dependency != null) {
                    try {
                        field.setAccessible(true);
                        field.set(instance, dependency);
                    } catch (IllegalAccessException e) {
                        throw new IoCException("Failed to inject field '" + field.getName()
                                + "' on " + instance.getClass().getName(), e);
                    }
                }
            }
            current = current.getSuperclass();
        }
    }

    private void injectMethods(Object instance) {
        Class<?> current = instance.getClass();
        while (current != null && current != Object.class) {
            for (Method method : current.getDeclaredMethods()) {
                Inject inject = method.getAnnotation(Inject.class);
                if (inject == null) {
                    continue;
                }
                Parameter[] params = method.getParameters();
                Object[] args = new Object[params.length];
                boolean skip = false;
                QualifierName methodQualifier = method.getAnnotation(QualifierName.class);
                for (int i = 0; i < params.length; i++) {
                    QualifierName paramQualifier = params[i].getAnnotation(QualifierName.class);
                    String q = paramQualifier != null ? paramQualifier.value()
                            : (methodQualifier != null ? methodQualifier.value() : null);
                    args[i] = resolveByType(params[i].getType(), q, inject.required());
                    if (args[i] == null && !inject.required()) {
                        skip = true;
                        break;
                    }
                }
                if (skip) {
                    continue;
                }
                try {
                    method.setAccessible(true);
                    method.invoke(instance, args);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new IoCException("Failed to invoke @Inject method '" + method.getName()
                            + "' on " + instance.getClass().getName(), e);
                }
            }
            current = current.getSuperclass();
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T resolveByType(Class<T> type, String qualifier, boolean required) {
        List<BeanDefinition> matches = new ArrayList<>();
        for (BeanDefinition def : beanDefinitions.values()) {
            if (type.isAssignableFrom(def.getBeanClass())) {
                matches.add(def);
            }
        }

        if (qualifier != null && !qualifier.isBlank()) {
            List<BeanDefinition> qualified = new ArrayList<>();
            for (BeanDefinition def : matches) {
                if (qualifier.equals(def.getBeanName()) || qualifier.equals(def.getQualifier())) {
                    qualified.add(def);
                }
            }
            matches = qualified;
        }

        if (matches.isEmpty()) {
            if (required) {
                throw new IoCException("No matching bean found for type " + type.getName()
                        + (qualifier != null ? " with qualifier '" + qualifier + "'" : ""));
            }
            return null;
        }
        if (matches.size() > 1) {
            List<String> names = new ArrayList<>();
            for (BeanDefinition m : matches) {
                names.add(m.getBeanName());
            }
            throw new IoCException("Ambiguous dependency for type " + type.getName()
                    + ". Found candidates: " + names + ". Use @QualifierName to disambiguate.");
        }
        return (T) getOrCreateBean(matches.get(0));
    }

    private void invokeLifecycleMethods(Object instance, Class<? extends Annotation> annotationType) {
        Class<?> current = instance.getClass();
        while (current != null && current != Object.class) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.isAnnotationPresent(annotationType)) {
                    if (method.getParameterCount() != 0) {
                        throw new IoCException("Lifecycle method '" + method.getName()
                                + "' annotated with @" + annotationType.getSimpleName()
                                + " must take 0 parameters");
                    }
                    try {
                        method.setAccessible(true);
                        method.invoke(instance);
                    } catch (IllegalAccessException | InvocationTargetException e) {
                        throw new IoCException("Lifecycle callback @" + annotationType.getSimpleName()
                                + " failed on " + instance.getClass().getName() + "." + method.getName(), e);
                    }
                }
            }
            current = current.getSuperclass();
        }
    }

    private String resolveBeanName(Class<?> beanClass) {
        ManagedBean mb = beanClass.getAnnotation(ManagedBean.class);
        if (mb != null && !mb.value().isBlank()) {
            return mb.value().trim();
        }
        TaskComponent tc = beanClass.getAnnotation(TaskComponent.class);
        if (tc != null && !tc.value().isBlank()) {
            return tc.value().trim();
        }
        return Introspector.decapitalize(beanClass.getSimpleName());
    }

    private BeanScope resolveScope(Class<?> beanClass) {
        ManagedBean mb = beanClass.getAnnotation(ManagedBean.class);
        return mb != null ? mb.scope() : BeanScope.SINGLETON;
    }

    private String resolveQualifier(Class<?> beanClass) {
        QualifierName q = beanClass.getAnnotation(QualifierName.class);
        return q != null ? q.value() : null;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IoCException("CustomIoCContainer has already been closed");
        }
    }

    private Set<Class<?>> findClasses(String basePackage) {
        Set<Class<?>> classes = new LinkedHashSet<>();
        String path = basePackage.replace('.', '/');
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try {
            Enumeration<URL> resources = loader.getResources(path);
            while (resources.hasMoreElements()) {
                URL resource = resources.nextElement();
                String protocol = resource.getProtocol();
                if ("file".equals(protocol)) {
                    String decoded = URLDecoder.decode(resource.getFile(), StandardCharsets.UTF_8);
                    scanDirectory(new File(decoded), basePackage, classes, loader);
                } else if ("jar".equals(protocol)) {
                    JarURLConnection conn = (JarURLConnection) resource.openConnection();
                    try (JarFile jar = conn.getJarFile()) {
                        Enumeration<JarEntry> entries = jar.entries();
                        while (entries.hasMoreElements()) {
                            String entryName = entries.nextElement().getName();
                            if (entryName.startsWith(path) && entryName.endsWith(".class") && !entryName.contains("$")) {
                                String className = entryName.substring(0, entryName.length() - 6).replace('/', '.');
                                loadClassQuietly(className, loader, classes);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            throw new IoCException("Failed to scan package '" + basePackage + "'", e);
        }
        return classes;
    }

    private void scanDirectory(File dir, String packageName, Set<Class<?>> classes, ClassLoader loader) {
        if (!dir.exists() || !dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                scanDirectory(file, packageName + "." + file.getName(), classes, loader);
            } else if (file.getName().endsWith(".class") && !file.getName().contains("$")) {
                String className = packageName + "." + file.getName().substring(0, file.getName().length() - 6);
                loadClassQuietly(className, loader, classes);
            }
        }
    }

    private void loadClassQuietly(String className, ClassLoader loader, Set<Class<?>> classes) {
        try {
            classes.add(Class.forName(className, false, loader));
        } catch (ClassNotFoundException | NoClassDefFoundError ignored) {
            // Skip classes whose optional runtime dependencies (e.g. Spring) aren't on the classpath
        }
    }
}
