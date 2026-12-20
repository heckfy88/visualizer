package com.demo.integrationmap.starter.mvc;

import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.model.HttpInfo;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.Param;
import com.demo.integrationmap.starter.OperationCollector;
import com.demo.integrationmap.starter.OperationDraft;
import com.demo.integrationmap.starter.ScanContext;
import com.demo.integrationmap.starter.support.Descriptions;
import com.demo.integrationmap.starter.support.Types;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.config.EmbeddedValueResolver;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * REST_IN: every handler method of every {@link RequestMappingHandlerMapping} whose controller is app
 * code. Paths include {@code server.servlet.context-path} and {@code spring.mvc.servlet.path}.
 * <p>
 * Offline there is no handler mapping bean: the same mapping code runs over the controllers' bean definitions
 * (see {@link OfflineMappings}). What only a running service has is lost there: path prefixes added in
 * {@code WebMvcConfigurer.configurePathMatch}.
 */
public class MvcCollector implements OperationCollector, Ordered {

    private static final DefaultParameterNameDiscoverer NAMES = new DefaultParameterNameDiscoverer();

    @Override
    public String name() {
        return "Spring MVC";
    }

    @Override
    public int getOrder() {
        return 10;
    }

    @Override
    public void collect(ScanContext context) {
        String contextPath = context.environment().getProperty("server.servlet.context-path", "");
        String servletPath = context.environment().getProperty("spring.mvc.servlet.path", "");
        Set<String> seen = new HashSet<>();
        for (Entry<RequestMappingInfo, HandlerMethod> entry : handlerMethods(context)) {
            HandlerMethod handler = entry.getValue();
            Class<?> controller = ClassUtils.getUserClass(handler.getBeanType());
            if (!context.isAppClass(controller)) {
                continue;
            }
            RequestMappingInfo info = entry.getKey();
            Set<String> methods = new TreeSet<>();
            for (RequestMethod method : info.getMethodsCondition().getMethods()) {
                methods.add(method.name());
            }
            if (methods.isEmpty()) {
                methods.add("ANY");
            }
            for (String pattern : new TreeSet<>(info.getPatternValues())) {
                String fullPath = Types.joinPaths(contextPath, servletPath, pattern);
                for (String httpMethod : methods) {
                    if (seen.add(httpMethod + " " + fullPath + " " + handler.getMethod())) {
                        context.add(draft(context, controller, handler, httpMethod, fullPath));
                    }
                }
            }
        }
    }

    /** What the service's handler mappings registered; offline, what they would register. */
    private static List<Entry<RequestMappingInfo, HandlerMethod>> handlerMethods(ScanContext context) {
        if (context.offline()) {
            return OfflineMappings.detect(context);
        }
        List<Entry<RequestMappingInfo, HandlerMethod>> result = new ArrayList<>();
        Map<String, RequestMappingHandlerMapping> mappings =
                context.beanFactory().getBeansOfType(RequestMappingHandlerMapping.class, false, false);
        for (RequestMappingHandlerMapping mapping : mappings.values()) {
            result.addAll(mapping.getHandlerMethods().entrySet());
        }
        return result;
    }

    /**
     * Spring's own mapping code, run outside the context: never registered as a bean and never initialized
     * against the application context, it only turns the annotations of a controller class into mapping info.
     */
    static final class OfflineMappings extends RequestMappingHandlerMapping {

        @Override
        protected void initHandlerMethods() {
            // nothing to look up: detect() hands over the controllers
        }

        /** Handler methods of every app bean that is a controller, as the service would register them. */
        static List<Entry<RequestMappingInfo, HandlerMethod>> detect(ScanContext context) {
            OfflineMappings mappings = new OfflineMappings();
            mappings.setEmbeddedValueResolver(new EmbeddedValueResolver(context.beanFactory()));
            mappings.afterPropertiesSet();
            List<Entry<RequestMappingInfo, HandlerMethod>> result = new ArrayList<>();
            context.forEachAppBean((beanName, type) -> {
                if (!AnnotatedElementUtils.hasAnnotation(type, Controller.class)) {
                    return;
                }
                Map<Method, RequestMappingInfo> methods = MethodIntrospector.selectMethods(type,
                        (MethodIntrospector.MetadataLookup<RequestMappingInfo>) method -> mappings.getMappingForMethod(method, type));
                methods.forEach((method, info) -> result.add(Map.entry(info, new HandlerMethod(beanName,
                        context.beanFactory(), AopUtils.selectInvocableMethod(method, type)))));
            });
            return result;
        }
    }

    private OperationDraft draft(ScanContext context, Class<?> controller, HandlerMethod handler,
                                 String httpMethod, String path) {
        Method method = ClassUtils.getMostSpecificMethod(handler.getMethod(), controller);
        OperationDraft draft = new OperationDraft(OperationKind.REST_IN);
        draft.idTail = httpMethod + " " + path;
        draft.ownerClass = controller;
        draft.methodName = method.getName();
        draft.method = method;
        draft.entryMethod = MethodRef.of(method);
        draft.op.http = new HttpInfo(httpMethod, path);
        draft.op.handler = controller.getName() + "#" + method.getName();
        draft.op.description = Descriptions.describe(method, controller);
        draft.op.technical = Descriptions.technical(method, controller) ? Boolean.TRUE : null;

        List<Param> params = new ArrayList<>();
        for (MethodParameter original : handler.getMethodParameters()) {
            MethodParameter parameter = original.clone();
            parameter.initParameterNameDiscovery(NAMES);
            if (parameter.hasParameterAnnotation(RequestBody.class)) {
                ResolvableType body = Types.unwrapBody(ResolvableType.forMethodParameter(parameter));
                draft.requestType = Types.bodyType(body);
                continue;
            }
            Param param = param(parameter);
            if (param != null) {
                params.add(param);
            }
        }
        draft.op.params = params;
        ResolvableType returnType = ResolvableType.forMethodReturnType(method, controller);
        draft.responseType = Types.bodyType(Types.unwrapBody(returnType));
        return draft;
    }

    private static Param param(MethodParameter parameter) {
        Class<?> type = parameter.nestedIfOptional().getNestedParameterType();
        boolean optional = parameter.getParameterType() == Optional.class;
        PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
        if (path != null) {
            return new Param("path", name(path.name(), path.value(), parameter), Types.openApiType(type), path.required() && !optional);
        }
        RequestParam query = parameter.getParameterAnnotation(RequestParam.class);
        if (query != null) {
            boolean required = query.required() && ValueConstants.DEFAULT_NONE.equals(query.defaultValue()) && !optional;
            return new Param("query", name(query.name(), query.value(), parameter), Types.openApiType(type), required);
        }
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null) {
            if (Map.class.isAssignableFrom(type) || type.getName().endsWith("HttpHeaders")) {
                return null;
            }
            boolean required = header.required() && ValueConstants.DEFAULT_NONE.equals(header.defaultValue()) && !optional;
            return new Param("header", name(header.name(), header.value(), parameter), Types.openApiType(type), required);
        }
        CookieValue cookie = parameter.getParameterAnnotation(CookieValue.class);
        if (cookie != null) {
            boolean required = cookie.required() && ValueConstants.DEFAULT_NONE.equals(cookie.defaultValue()) && !optional;
            return new Param("cookie", name(cookie.name(), cookie.value(), parameter), Types.openApiType(type), required);
        }
        // Spring treats an unannotated simple parameter as an optional request parameter.
        if (parameter.getParameterAnnotations().length == 0 && BeanUtils.isSimpleProperty(type)) {
            String name = parameter.getParameterName();
            if (name != null) {
                return new Param("query", name, Types.openApiType(type), false);
            }
        }
        return null;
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
}
