package com.demo.integrationmap.starter;

import com.demo.integrationmap.bytecode.BytecodeIndex;
import com.demo.integrationmap.bytecode.ClassBytesSource;
import com.demo.integrationmap.bytecode.SendSite;
import com.demo.integrationmap.bytecode.SendSiteAnalyzer;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.util.ClassUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The bytecode side of a scan: the index of app classes and the analyzed Kafka send sites.
 */
public final class BytecodeScan {

    private final BytecodeIndex index;
    private final List<SendSite> sendSites;
    private final List<String> failures;
    private final int classCount;

    private BytecodeScan(BytecodeIndex index, List<SendSite> sendSites, List<String> failures, int classCount) {
        this.index = index;
        this.sendSites = sendSites;
        this.failures = failures;
        this.classCount = classCount;
    }

    public static BytecodeScan create(ScanContext context) {
        Set<String> classNames = appClassNames(context);
        BytecodeIndex index = BytecodeIndex.build(ClassBytesSource.of(context.classLoader()), classNames);
        List<String> failures = new ArrayList<>(index.failures());
        List<SendSite> sites = new SendSiteAnalyzer(index).analyzeAll(failures);
        return new BytecodeScan(index, sites, failures, classNames.size());
    }

    /** Class names in the app packages, read from class files (this works inside fat jars). */
    static Set<String> appClassNames(ScanContext context) {
        Set<String> names = new TreeSet<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(context.classLoader());
        MetadataReaderFactory readers = new SimpleMetadataReaderFactory(resolver);
        for (String pkg : context.appPackages()) {
            try {
                Resource[] resources = resolver.getResources(
                        "classpath*:" + ClassUtils.convertClassNameToResourcePath(pkg) + "/**/*.class");
                for (Resource resource : resources) {
                    try {
                        String name = readers.getMetadataReader(resource).getClassMetadata().getClassName();
                        if (context.isAppClass(name)) {
                            names.add(name);
                        }
                    } catch (Throwable ignored) {
                        // unreadable class files are skipped
                    }
                }
            } catch (Throwable ignored) {
                // a package that can't be listed is skipped
            }
        }
        return names;
    }

    public BytecodeIndex index() {
        return index;
    }

    public List<SendSite> sendSites() {
        return sendSites;
    }

    public List<String> failures() {
        return failures;
    }

    public int classCount() {
        return classCount;
    }
}
