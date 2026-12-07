package dev.sharpy.localaze.spring;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Localaze's configuration, under {@code localaze.*}. Only {@code localaze.api-key}
 * is needed in production; every other property has a working default.
 */
@ConfigurationProperties(prefix = "localaze")
public class LocalazeProperties {

    /** Whether to configure Localaze. Off leaves the generated type uninjectable. */
    private boolean enabled = true;

    /**
     * The integration key, which decides the environment the service reads. Without one,
     * refresh is off and the service renders the text it was built with.
     */
    private String apiKey;

    /** The Localaze server. */
    private String baseUrl = "https://localaze.com";

    /**
     * Which newer releases a running service takes without a redeploy: minor-and-patch,
     * patch-only or none. A major is never taken, because the generated code no longer fits it.
     */
    private String policy = "minor-and-patch";

    /** A version to serve and stay on, instead of following the environment. */
    private String pinnedVersion;

    /**
     * Whether to check for updates in the background, starting once the application is ready.
     * Off under Spring's test support unless a test sets it.
     */
    private boolean refresh = true;

    /** How often to check for updates. Each check is jittered, and failures back off. */
    private Duration refreshInterval = Duration.ofSeconds(60);

    /** How long one request to Localaze may take, and the most a check can delay shutdown. */
    private Duration timeout = Duration.ofSeconds(10);

    /** Whether an update applies as soon as it arrives, rather than when the service calls applyPending. */
    private boolean applyImmediately = true;

    /** A directory to keep updates in across restarts. None keeps them in memory. */
    private String cacheDirectory;

    /** The classpath folder holding the bundled catalogs, as the generator wrote them. */
    private String assetPath = "localaze";

    /** The language when nothing else decides. Defaults to the release's source language. */
    private String defaultLocale;

    /**
     * Values the service stores, mapped to the languages they mean, such as AZE=az. Matched
     * without regard to case, for requests and for forLocale alike.
     */
    private Map<String, String> aliases = new LinkedHashMap<>();

    /**
     * The generated class to use, such as com.example.localaze.Localaze. Needed only when the
     * classpath holds more than one.
     */
    private String generatedClass;

    /** How a request's language is chosen. */
    private final Request request = new Request();

    /** @return whether to configure Localaze */
    public boolean isEnabled() {
        return enabled;
    }

    /** @param enabled whether to configure Localaze */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** @return the integration key, or null */
    public String getApiKey() {
        return apiKey;
    }

    /** @param apiKey the integration key */
    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    /** @return the Localaze server */
    public String getBaseUrl() {
        return baseUrl;
    }

    /** @param baseUrl the Localaze server */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /** @return the update policy's name */
    public String getPolicy() {
        return policy;
    }

    /** @param policy minor-and-patch, patch-only or none */
    public void setPolicy(String policy) {
        this.policy = policy;
    }

    /** @return the pinned version, or null */
    public String getPinnedVersion() {
        return pinnedVersion;
    }

    /** @param pinnedVersion a version to serve and stay on */
    public void setPinnedVersion(String pinnedVersion) {
        this.pinnedVersion = pinnedVersion;
    }

    /** @return whether to check for updates */
    public boolean isRefresh() {
        return refresh;
    }

    /** @param refresh whether to check for updates */
    public void setRefresh(boolean refresh) {
        this.refresh = refresh;
    }

    /** @return how often to check */
    public Duration getRefreshInterval() {
        return refreshInterval;
    }

    /** @param refreshInterval how often to check */
    public void setRefreshInterval(Duration refreshInterval) {
        this.refreshInterval = refreshInterval;
    }

    /** @return how long one request may take */
    public Duration getTimeout() {
        return timeout;
    }

    /** @param timeout how long one request may take */
    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }

    /** @return whether an update applies as soon as it arrives */
    public boolean isApplyImmediately() {
        return applyImmediately;
    }

    /** @param applyImmediately whether an update applies as soon as it arrives */
    public void setApplyImmediately(boolean applyImmediately) {
        this.applyImmediately = applyImmediately;
    }

    /** @return the cache directory, or null */
    public String getCacheDirectory() {
        return cacheDirectory;
    }

    /** @param cacheDirectory a directory to keep updates in */
    public void setCacheDirectory(String cacheDirectory) {
        this.cacheDirectory = cacheDirectory;
    }

    /** @return the classpath folder of the bundled catalogs */
    public String getAssetPath() {
        return assetPath;
    }

    /** @param assetPath the classpath folder of the bundled catalogs */
    public void setAssetPath(String assetPath) {
        this.assetPath = assetPath;
    }

    /** @return the default language, or null for the source language */
    public String getDefaultLocale() {
        return defaultLocale;
    }

    /** @param defaultLocale the language when nothing else decides */
    public void setDefaultLocale(String defaultLocale) {
        this.defaultLocale = defaultLocale;
    }

    /** @return stored values and the languages they mean */
    public Map<String, String> getAliases() {
        return aliases;
    }

    /** @param aliases stored values and the languages they mean */
    public void setAliases(Map<String, String> aliases) {
        this.aliases = aliases;
    }

    /** @return the generated class's name, or null to find it */
    public String getGeneratedClass() {
        return generatedClass;
    }

    /** @param generatedClass the generated class's name */
    public void setGeneratedClass(String generatedClass) {
        this.generatedClass = generatedClass;
    }

    /** @return how a request's language is chosen */
    public Request getRequest() {
        return request;
    }

    /**
     * Where a request's language may come from besides the service's own
     * {@link LocalazeLocaleSource}s and {@code Accept-Language}.
     */
    public static class Request {

        /** A query parameter naming the language, such as lang. Off unless named. */
        private String queryParameter;

        /** A cookie naming the language. Off unless named. */
        private String cookie;

        /**
         * Whether to set Content-Language and Vary: Accept-Language on a response that renders text.
         * Off by default, because both change how a cache in front treats responses.
         */
        private boolean contentLanguage;

        /** @return the query parameter, or null */
        public String getQueryParameter() {
            return queryParameter;
        }

        /** @param queryParameter a query parameter naming the language */
        public void setQueryParameter(String queryParameter) {
            this.queryParameter = queryParameter;
        }

        /** @return the cookie, or null */
        public String getCookie() {
            return cookie;
        }

        /** @param cookie a cookie naming the language */
        public void setCookie(String cookie) {
            this.cookie = cookie;
        }

        /** @return whether to set Content-Language and Vary */
        public boolean isContentLanguage() {
            return contentLanguage;
        }

        /** @param contentLanguage whether to set Content-Language and Vary */
        public void setContentLanguage(boolean contentLanguage) {
            this.contentLanguage = contentLanguage;
        }
    }
}
