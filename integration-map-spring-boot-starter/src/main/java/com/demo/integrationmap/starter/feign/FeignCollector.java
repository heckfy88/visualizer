package com.demo.integrationmap.starter.feign;

import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.model.ClientInfo;
import com.demo.integrationmap.model.HttpInfo;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.Param;
import com.demo.integrationmap.model.WarningCode;
import com.demo.integrationmap.starter.OperationCollector;
import com.demo.integrationmap.starter.OperationDraft;
import com.demo.integrationmap.starter.ScanContext;
import com.demo.integrationmap.starter.support.Descriptions;
import com.demo.integrationmap.starter.support.Types;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.SpringQueryMap;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.AnnotationAttributes;
import org.springframework.core.annotation.SynthesizingMethodParameter;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ValueConstants;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * REST_OUT: every bean whose type is an interface annotated with {@code @FeignClient}, found through
 * bean definitions so clients from shared libraries count too.
 */
public class FeignCollector implements OperationCollector, Ordered {

    private static final DefaultParameterNameDiscoverer NAMES = new DefaultParameterNameDiscoverer();

    @Override
    public String name() {
        return "OpenFeign";
    }

    @Override
    public int getOrder() {
        return 20;
    }

    @Override
    public void collect(ScanContext context) {
        Set<Class<?>> clients = new LinkedHashSet<>();
        for (String beanName : context.beanFactory().getBeanDefinitionNames()) {
            try {
                Class<?> type = context.beanFactory().getType(beanName, false);
                if (type == null) {
                    continue;
                }
                type = ClassUtils.getUserClass(type);
                // a created client is a JDK proxy: look at the interfaces it implements
                Class<?>[] candidates = Proxy.isProxyClass(type) ? type.getInterfaces() : new Class<?>[]{type};
                for (Class<?> candidate : candidates) {
                    if (candidate.isInterface() && AnnotatedElementUtils.hasAnnotation(candidate, FeignClient.class)) {
                        clients.add(candidate);
                    }
                }
            } catch (Throwable ignored) {
                // skip beans we can't inspect
            }
        }
        for (Class<?> client : clients) {
            collectClient(context, client);
        }
    }

    private void collectClient(ScanContext context, Class<?> client) {
        AnnotationAttributes attributes =
                AnnotatedElementUtils.findMergedAnnotationAttributes(client, FeignClient.class, false, false);
        if (attributes == null) {
            return;
        }
        String rawName = firstText(attributes.getString("name"), attributes.getString("value"));
        String name = context.resolvePlaceholders(rawName);
        String contextId = context.resolvePlaceholders(attributes.getString("contextId"));
        String rawUrl = attributes.getString("url");
        String urlSource = StringUtils.hasText(rawUrl) ? rawUrl : null;
        if (!StringUtils.hasText(rawUrl)) {
            for (String key : new String[]{contextId, name}) {
                if (!StringUtils.hasText(key)) {
                    continue;
                }
                String property = "spring.cloud.openfeign.client.config." + key + ".url";
                if (context.environment().containsProperty(property)) {
                    urlSource = "${" + property + "}";
                    break;
                }
            }
        }
        String url = urlSource == null ? null : context.resolvePlaceholders(urlSource);
        boolean unresolvedUrl = url != null && url.contains("${");
        if (url != null && !unresolvedUrl) {
            url = url.trim();
            if (!url.contains("://")) {
                url = "http://" + url; // what Feign does
            }
            while (url.endsWith("/")) {
                url = url.substring(0, url.length() - 1);
            }
        }
        String rawPath = attributes.getString("path");
        String path = Types.normalizePath(context.resolvePlaceholders(rawPath));
        ClientInfo info = new ClientInfo(name,
                StringUtils.hasText(contextId) && !contextId.equals(name) ? contextId : null,
                url, urlSource != null && !urlSource.equals(url) ? urlSource : null,
                path, StringUtils.hasText(rawPath) && !rawPath.equals(path) ? rawPath : null);

        List<Method> methods = new ArrayList<>(Arrays.asList(client.getMethods()));
        methods.sort(Comparator.comparing(Method::getName).thenComparing(m -> Arrays.toString(m.getParameterTypes())));
        for (Method method : methods) {
            if (method.isDefault() || Modifier.isStatic(method.getModifiers()) || method.getDeclaringClass() == Object.class
                    || method.isSynthetic() || method.isBridge()) {
                continue;
            }
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null) {
                continue;
            }
            context.add(draft(context, client, method, mapping, info, unresolvedUrl));
        }
    }

    private OperationDraft draft(ScanContext context, Class<?> client, Method method, RequestMapping mapping,
                                 ClientInfo info, boolean unresolvedUrl) {
        OperationDraft draft = new OperationDraft(OperationKind.REST_OUT);
        draft.ownerClass = client;
        draft.methodName = method.getName();
        draft.parameterTypeNames = Types.simpleNames(method.getParameterTypes());
        draft.callKeys.add(MethodRef.of(method));
        if (method.getDeclaringClass() != client) {
            draft.callKeys.add(MethodRef.of(method).withOwner(client));
        }
        String httpMethod = mapping.method().length > 0 ? mapping.method()[0].name() : "GET";
        String rawPath = mapping.path().length > 0 ? mapping.path()[0] : "";
        String methodPath = Types.normalizePath(context.resolvePlaceholders(rawPath));
        draft.op.http = new HttpInfo(httpMethod, methodPath.isEmpty() ? "/" : methodPath);
        draft.op.client = info;
        draft.op.handler = client.getName() + "#" + method.getName();
        draft.op.description = Descriptions.describe(method, client);

        List<Param> params = new ArrayList<>();
        MethodParameter body = null;
        List<MethodParameter> unannotated = new ArrayList<>();
        for (int i = 0; i < method.getParameterCount(); i++) {
            MethodParameter parameter = new SynthesizingMethodParameter(method, i).withContainingClass(client);
            parameter.initParameterNameDiscovery(NAMES);
            Class<?> type = parameter.getParameterType();
            if (parameter.hasParameterAnnotation(RequestBody.class)) {
                body = parameter;
                continue;
            }
            PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
            if (path != null) {
                params.add(new Param("path", name(path.name(), path.value(), parameter), Types.openApiType(type), true));
                continue;
            }
            RequestParam query = parameter.getParameterAnnotation(RequestParam.class);
            if (query != null) {
                if (Map.class.isAssignableFrom(type)) {
                    continue;
                }
                params.add(new Param("query", name(query.name(), query.value(), parameter), Types.openApiType(type),
                        query.required() && ValueConstants.DEFAULT_NONE.equals(query.defaultValue())));
                continue;
            }
            RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
            if (header != null) {
                if (!Map.class.isAssignableFrom(type)) {
                    params.add(new Param("header", name(header.name(), header.value(), parameter), Types.openApiType(type),
                            header.required() && ValueConstants.DEFAULT_NONE.equals(header.defaultValue())));
                }
                continue;
            }
            CookieValue cookie = parameter.getParameterAnnotation(CookieValue.class);
            if (cookie != null) {
                params.add(new Param("cookie", name(cookie.name(), cookie.value(), parameter), Types.openApiType(type),
                        cookie.required()));
                continue;
            }
            if (parameter.hasParameterAnnotation(SpringQueryMap.class) || parameter.hasParameterAnnotation(RequestPart.class)
                    || type == URI.class || parameter.getParameterAnnotations().length > 0) {
                continue;
            }
            unannotated.add(parameter);
        }
        if (body == null && unannotated.size() == 1) {
            body = unannotated.get(0); // Feign sends the single unannotated parameter as the body
        }
        if (body != null) {
            draft.requestType = Types.bodyType(Types.unwrapBody(ResolvableType.forMethodParameter(body)));
        }
        draft.op.params = params;
        draft.responseType = Types.bodyType(Types.unwrapBody(ResolvableType.forMethodReturnType(method, client)));
        if (unresolvedUrl) {
            draft.warn(WarningCode.UNRESOLVED_URL, client.getName(),
                    "The url of Feign client '" + info.name() + "' has a placeholder with no value: "
                            + info.urlSource() + ". Set the property in this environment.");
        }
        return draft;
    }

    private static String name(String declared, String value, MethodParameter parameter) {
        if (StringUtils.hasText(declared)) {
            return declared;
        }
        if (StringUtils.hasText(value)) {
            return value;
        }
        String name = parameter.getParameterName();
        return name == null ? "arg" + parameter.getParameterIndex() : name;
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return "";
    }
}
