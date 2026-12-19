import type { JsonSchema, Param, PresetEntry, TypeRef } from '../api/types';

/**
 * The demo landscape of spec section 7, declared compactly. build.ts derives the GraphResponse from it
 * (links, topics, externals, ghosts, counts, coverage, fields, sensitive fields, issues).
 */

// ---------------------------------------------------------------- schema helpers

const ref = (name: string): JsonSchema => ({ $ref: `#/components/schemas/${name}` });
const str = (o: JsonSchema = {}): JsonSchema => ({ type: 'string', ...o });
const i32 = (o: JsonSchema = {}): JsonSchema => ({ type: 'integer', format: 'int32', ...o });
const i64 = (o: JsonSchema = {}): JsonSchema => ({ type: 'integer', format: 'int64', ...o });
const dec = (o: JsonSchema = {}): JsonSchema => ({ type: 'number', ...o });
const bool = (o: JsonSchema = {}): JsonSchema => ({ type: 'boolean', ...o });
const date = (o: JsonSchema = {}): JsonSchema => ({ type: 'string', format: 'date', ...o });
const dt = (o: JsonSchema = {}): JsonSchema => ({ type: 'string', format: 'date-time', ...o });
const en = (values: string[], o: JsonSchema = {}): JsonSchema => ({ type: 'string', enum: values, ...o });
const arr = (items: JsonSchema, o: JsonSchema = {}): JsonSchema => ({ type: 'array', items, ...o });
const obj = (properties: Record<string, JsonSchema>, required: string[] = [], description?: string): JsonSchema => ({
  type: 'object',
  ...(required.length ? { required } : {}),
  properties,
  ...(description ? { description } : {}),
});

const passport = () => str({ pattern: '^\\d{4} \\d{6}$', description: 'Passport series and number', example: '4510 123456' });
const productCode = () => str({ pattern: '^[A-Z0-9_]{3,20}$', description: 'Card product code', example: 'CLASSIC_VISA' });
const limit = (description?: string) => i64({ minimum: 0, maximum: 3000000, ...(description ? { description } : {}), example: 150000 });
const currency = () => str({ pattern: '^[A-Z]{3}$', description: 'ISO 4217 currency code', example: 'RUB' });
const branch = () => str({ pattern: '^\\d{4}$', description: 'Branch code', example: '0012' });
const uuid = (description?: string) => str({ format: 'uuid', ...(description ? { description } : {}) });
const fullName = () => str({ minLength: 2, maxLength: 120, description: 'Full name as in the passport', example: 'Ivan Petrov' });
const birthDate = () => date({ description: 'Date of birth', example: '1988-04-12' });
const phone = () => str({ pattern: '^\\+7\\d{10}$', example: '+79161234567' });
const email = () => str({ format: 'email', maxLength: 254, example: 'ivan.petrov@example.com' });

const PAYMENT = ['VISA', 'MASTERCARD', 'MIR'];
const DECISION = ['APPROVED', 'DECLINED', 'MANUAL_REVIEW'];
const CHANNEL = ['WEB', 'MOBILE'];
const APP_STATUS = ['SUBMITTED', 'APPROVED', 'DECLINED', 'MANUAL_REVIEW', 'CARD_IN_PRODUCTION', 'CARD_SHIPPED'];
const PRODUCTION = ['ACCEPTED', 'IN_PRODUCTION', 'SHIPPED', 'DELIVERED', 'REJECTED'];
const SEGMENT = ['MASS', 'PREMIUM', 'PRIVATE'];
const CARD_STATUS = ['ACTIVE', 'BLOCKED', 'CLOSED'];
const BLOCK_REASON = ['LOST', 'STOLEN', 'FRAUD_SUSPECTED', 'CLIENT_REQUEST'];
const BATCH_STATUS = ['BUILDING', 'READY', 'SENT'];

// ---------------------------------------------------------------- declarations

export interface MockOp {
  kind: 'REST_IN' | 'REST_OUT' | 'KAFKA_IN' | 'KAFKA_OUT' | 'SCHEDULED';
  operationId: string;
  handler: string;
  line?: number;
  description?: string;
  technical?: boolean;
  http?: { method: string; path: string };
  client?: { name: string; url?: string; urlSource?: string; path?: string };
  kafka?: {
    topics?: string[];
    topicPattern?: string;
    groupId?: string;
    topicsSource?: string[];
    topic?: string;
    resolvedBy?: 'CONSTANT' | 'BEAN_FIELD' | 'CONFIG_PROPERTIES' | 'STATIC_FIELD' | 'ANNOTATION' | 'UNRESOLVED';
    topicSource?: string;
  };
  schedule?: { cron?: string; fixedDelay?: string; source?: string };
  params?: Param[];
  request?: TypeRef;
  response?: TypeRef;
  payload?: TypeRef;
  triggers?: string[];
}

export interface MockService {
  name: string;
  team: string;
  description: string;
  port: number;
  contextPath?: string;
  pkg: string;
  ops: MockOp[];
  schemas: Record<string, JsonSchema>;
}

const t = (pkg: string, cls: string, schema?: string): TypeRef => ({ type: `${pkg}.${cls}`, schema: schema ?? cls });
const path = (name: string): Param => ({ in: 'path', name, type: 'string', required: true });

export const SERVICES: MockService[] = [
  {
    name: 'application-service',
    team: 'Origination',
    description: 'Accepts card applications from web and mobile',
    port: 18081,
    pkg: 'com.demo.cards.application',
    ops: [
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:POST /ui/api/v1/card-applications',
        handler: 'com.demo.cards.application.web.ApplicationUiController#submit',
        line: 32,
        description: 'Submit a card application',
        http: { method: 'POST', path: '/ui/api/v1/card-applications' },
        request: t('com.demo.cards.application.api', 'CardApplicationRequest'),
        response: t('com.demo.cards.application.api', 'ApplicationCreatedResponse'),
        triggers: [
          'REST_OUT:ProductCatalogClient#getProductModel',
          'REST_OUT:ReferenceDataClient#getBranch',
          'KAFKA_OUT:ApplicationEventPublisher#publishSubmitted:card.application.submitted',
        ],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /ui/api/v1/card-applications/{applicationId}',
        handler: 'com.demo.cards.application.web.ApplicationUiController#status',
        line: 38,
        description: 'Show the client the status of their application',
        http: { method: 'GET', path: '/ui/api/v1/card-applications/{applicationId}' },
        params: [path('applicationId')],
        response: t('com.demo.cards.application.api', 'ApplicationStatusView'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/card-applications/{applicationId}',
        handler: 'com.demo.cards.application.web.ApplicationInternalController#details',
        line: 23,
        description: 'Read a full application for enrichment',
        http: { method: 'GET', path: '/api/v1/card-applications/{applicationId}' },
        params: [path('applicationId')],
        response: t('com.demo.cards.application.api', 'CardApplicationDetails'),
        triggers: [],
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ProductCatalogClient#getProductModel',
        handler: 'com.demo.cards.application.client.ProductCatalogClient#getProductModel',
        description: 'Checks that the requested product exists and reads its limits',
        client: { name: 'product-catalog', url: 'http://product-catalog-service:8080', urlSource: '${clients.product-catalog.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/product-models/{productCode}' },
        params: [path('productCode')],
        response: t('com.demo.cards.application.client', 'ProductModelDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ReferenceDataClient#getBranch',
        handler: 'com.demo.cards.application.client.ReferenceDataClient#getBranch',
        description: 'Checks the pickup branch',
        client: { name: 'reference-data', url: 'http://reference-data-service:8080/reference', urlSource: '${clients.reference-data.url}', path: '/api/v1' },
        http: { method: 'GET', path: '/branches/{branchCode}' },
        params: [path('branchCode')],
        response: t('com.demo.cards.application.client', 'BranchDto'),
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:ApplicationStatusListener#onDecision',
        handler: 'com.demo.cards.application.kafka.ApplicationStatusListener#onDecision',
        line: 20,
        description: 'Records the scoring decision on the application',
        kafka: { topics: ['card.decision.made'], groupId: 'application-service', topicsSource: ['${app.kafka.topics.decision-made}'] },
        payload: t('com.demo.cards.application.kafka', 'DecisionEvent'),
        triggers: [],
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:ApplicationStatusListener#onProductionStatus',
        handler: 'com.demo.cards.application.kafka.ApplicationStatusListener#onProductionStatus',
        line: 26,
        description: 'Shows card production progress to the client',
        kafka: { topics: [], topicPattern: 'card\\.production\\..*', groupId: 'application-service' },
        payload: t('com.demo.cards.application.kafka', 'ProductionStatusEvent'),
        triggers: [],
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:ApplicationEventPublisher#publishSubmitted:card.application.submitted',
        handler: 'com.demo.cards.application.kafka.ApplicationEventPublisher#publishSubmitted',
        line: 22,
        description: 'Announces a new application so it gets enriched and scored',
        kafka: { topic: 'card.application.submitted', resolvedBy: 'BEAN_FIELD', topicSource: '${app.kafka.topics.application-submitted}' },
        payload: t('com.demo.cards.application.kafka', 'ApplicationSubmittedEvent'),
      },
    ],
    schemas: {
      CardApplicationRequest: obj(
        {
          passportNumber: passport(),
          productCode: productCode(),
          requestedLimit: limit('Credit limit the client asks for, in currency units'),
          currency: currency(),
          branchCode: str({ pattern: '^\\d{4}$', description: 'Branch where the client will pick up the card', example: '0012' }),
          channel: en(CHANNEL, { description: 'Where the application came from' }),
        },
        ['branchCode', 'channel', 'currency', 'passportNumber', 'productCode', 'requestedLimit'],
        "A client's application for a credit card",
      ),
      ApplicationCreatedResponse: obj(
        { applicationId: uuid('Application id'), status: en(APP_STATUS), submittedAt: dt() },
        ['applicationId', 'status', 'submittedAt'],
      ),
      ApplicationStatusView: obj(
        {
          applicationId: str({ description: 'Application id' }),
          status: en(APP_STATUS),
          productCode: str({ description: 'Card product', example: 'CLASSIC_VISA' }),
          approvedLimit: i64({ description: 'Approved credit limit, when approved', example: 120000 }),
          updatedAt: dt(),
        },
        ['applicationId', 'status'],
        'What the client sees about their application',
      ),
      CardApplicationDetails: obj(
        {
          applicationId: str(),
          passportNumber: passport(),
          productCode: productCode(),
          requestedLimit: limit(),
          currency: currency(),
          branchCode: branch(),
          channel: en(CHANNEL),
          status: en(APP_STATUS),
          submittedAt: dt(),
        },
        ['applicationId', 'branchCode', 'channel', 'currency', 'passportNumber', 'productCode', 'requestedLimit', 'status', 'submittedAt'],
        'Full application, for internal processing',
      ),
      ProductModelDto: obj(
        {
          code: str(),
          name: str(),
          creditLimitMin: i64({ description: 'Smallest credit limit of the product' }),
          creditLimitMax: i64({ description: 'Largest credit limit of the product' }),
          currency: str(),
        },
        ['code'],
        'The part of a product model this service reads',
      ),
      BranchDto: obj({ branchCode: str(), name: str(), city: str(), regionCode: str() }, ['branchCode']),
      ApplicationSubmittedEvent: obj(
        {
          applicationId: str(),
          passportNumber: passport(),
          productCode: str(),
          requestedLimit: i64(),
          currency: str(),
          branchCode: str(),
          channel: en(CHANNEL),
          submittedAt: dt(),
        },
        ['applicationId', 'branchCode', 'channel', 'currency', 'passportNumber', 'productCode', 'requestedLimit', 'submittedAt'],
        'A new card application',
      ),
      DecisionEvent: obj({ applicationId: str(), decision: en(DECISION), approvedLimit: i64() }, ['applicationId', 'decision']),
      ProductionStatusEvent: obj({ batchId: str(), status: en(PRODUCTION) }, ['batchId', 'status']),
    },
  },
  {
    name: 'product-catalog-service',
    team: 'Product Dictionary',
    description: 'Card products, their limits and plastic designs',
    port: 18082,
    pkg: 'com.demo.cards.catalog',
    ops: [
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/product-models/{productCode}',
        handler: 'com.demo.cards.catalog.web.ProductModelController#getProductModel',
        line: 27,
        description: 'Read a card product model with its limits',
        http: { method: 'GET', path: '/api/v1/product-models/{productCode}' },
        params: [path('productCode')],
        response: t('com.demo.cards.catalog.model', 'ProductModel'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/product-models',
        handler: 'com.demo.cards.catalog.web.ProductModelController#listProductModels',
        line: 34,
        http: { method: 'GET', path: '/api/v1/product-models' },
        response: { type: 'java.util.List<com.demo.cards.catalog.model.ProductModel>', inline: arr(ref('ProductModel')) },
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:POST /internal/admin/cache/evict',
        handler: 'com.demo.cards.catalog.web.CacheAdminController#evict',
        line: 19,
        description: 'Evicts the product cache',
        technical: true,
        http: { method: 'POST', path: '/internal/admin/cache/evict' },
        triggers: [],
      },
    ],
    schemas: {
      ProductModel: obj(
        {
          code: productCode(),
          name: str({ minLength: 1, maxLength: 100, example: 'Classic Visa' }),
          paymentSystem: en(PAYMENT),
          currency: currency(),
          creditLimitMin: limit('Smallest credit limit'),
          creditLimitMax: limit('Largest credit limit'),
          plasticDesignCode: str({ pattern: '^PD-\\d{3}$', example: 'PD-101' }),
          annualFee: dec({ minimum: 0, example: 990 }),
          validityYears: i32({ minimum: 1, maximum: 10, example: 5 }),
          active: bool(),
        },
        ['code', 'creditLimitMax', 'creditLimitMin', 'name', 'paymentSystem', 'plasticDesignCode'],
        'A card product',
      ),
    },
  },
  {
    name: 'reference-data-service',
    team: 'Platform',
    description: 'Branches, currencies and other dictionaries',
    port: 18083,
    contextPath: '/reference',
    pkg: 'com.demo.cards.reference',
    ops: [
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /reference/api/v1/branches/{branchCode}',
        handler: 'com.demo.cards.reference.web.BranchController#getBranch',
        line: 21,
        description: 'Read a branch',
        http: { method: 'GET', path: '/reference/api/v1/branches/{branchCode}' },
        params: [path('branchCode')],
        response: t('com.demo.cards.reference.model', 'Branch'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /reference/api/v1/currencies/{currencyCode}',
        handler: 'com.demo.cards.reference.web.CurrencyController#getCurrency',
        line: 18,
        description: 'Read a currency',
        http: { method: 'GET', path: '/reference/api/v1/currencies/{currencyCode}' },
        params: [path('currencyCode')],
        response: t('com.demo.cards.reference.model', 'Currency'),
        triggers: [],
      },
    ],
    schemas: {
      Branch: obj(
        {
          branchCode: branch(),
          name: str({ example: 'Tverskaya' }),
          city: str({ example: 'Moscow' }),
          address: str(),
          regionCode: str({ pattern: '^\\d{2}$', example: '77' }),
          timeZone: str({ example: 'Europe/Moscow' }),
        },
        ['branchCode', 'city', 'name'],
      ),
      Currency: obj(
        {
          code: currency(),
          numericCode: str({ pattern: '^\\d{3}$', example: '643' }),
          name: str({ example: 'Russian ruble' }),
          minorUnits: i32({ minimum: 0, maximum: 4, example: 2 }),
        },
        ['code', 'name'],
      ),
    },
  },
  {
    name: 'client-profile-service',
    team: 'Client Data',
    description: 'Client master data and contacts',
    port: 18084,
    pkg: 'com.demo.cards.clientprofile',
    ops: [
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:POST /api/v1/clients/search',
        handler: 'com.demo.cards.clientprofile.web.ClientController#search',
        line: 30,
        description: 'Find a client by passport',
        http: { method: 'POST', path: '/api/v1/clients/search' },
        request: t('com.demo.cards.clientprofile.api', 'ClientSearchRequest'),
        response: t('com.demo.cards.clientprofile.api', 'ClientProfile'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/clients/{clientId}',
        handler: 'com.demo.cards.clientprofile.web.ClientController#getClient',
        line: 36,
        http: { method: 'GET', path: '/api/v1/clients/{clientId}' },
        params: [path('clientId')],
        response: t('com.demo.cards.clientprofile.api', 'ClientProfile'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/clients/{clientId}/contacts',
        handler: 'com.demo.cards.clientprofile.web.ClientController#getContacts',
        line: 42,
        description: 'Read how to reach the client',
        http: { method: 'GET', path: '/api/v1/clients/{clientId}/contacts' },
        params: [path('clientId')],
        response: t('com.demo.cards.clientprofile.api', 'ClientContacts'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:PUT /api/v1/clients/{clientId}',
        handler: 'com.demo.cards.clientprofile.web.ClientController#update',
        line: 49,
        description: "Update the client's contacts",
        http: { method: 'PUT', path: '/api/v1/clients/{clientId}' },
        params: [path('clientId')],
        request: t('com.demo.cards.clientprofile.api', 'ClientUpdateRequest'),
        response: t('com.demo.cards.clientprofile.api', 'ClientProfile'),
        triggers: ['KAFKA_OUT:ClientProfileEvents#publishUpdated:client.profile.updated'],
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:ClientProfileEvents#publishUpdated:client.profile.updated',
        handler: 'com.demo.cards.clientprofile.kafka.ClientProfileEvents#publishUpdated',
        line: 24,
        description: 'Announces a profile change',
        kafka: { topic: 'client.profile.updated', resolvedBy: 'CONSTANT' },
        payload: t('com.demo.cards.clientprofile.kafka', 'ClientProfileUpdatedEvent'),
      },
    ],
    schemas: {
      ClientSearchRequest: obj({ passportNumber: passport() }, ['passportNumber']),
      ClientProfile: obj(
        {
          clientId: str({ example: 'C-100234' }),
          fullName: fullName(),
          birthDate: birthDate(),
          passportNumber: passport(),
          phone: phone(),
          email: email(),
          segment: en(SEGMENT),
        },
        ['birthDate', 'clientId', 'fullName', 'passportNumber', 'segment'],
        'A client',
      ),
      ClientContacts: obj(
        { clientId: str(), phone: phone(), email: email(), preferredChannel: en(['SMS', 'PUSH', 'EMAIL']) },
        ['clientId'],
      ),
      ClientUpdateRequest: obj({ phone: phone(), email: email() }),
      ClientProfileUpdatedEvent: obj({ clientId: str(), changedFields: arr(str()), updatedAt: dt() }, ['clientId', 'updatedAt']),
    },
  },
  {
    name: 'enrichment-service',
    team: 'Client Data',
    description: 'Adds client data to new applications',
    port: 18085,
    pkg: 'com.demo.cards.enrichment',
    ops: [
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:ApplicationSubmittedListener#onSubmitted',
        handler: 'com.demo.cards.enrichment.kafka.ApplicationSubmittedListener#onSubmitted',
        line: 25,
        description: 'Enriches a new application with client data',
        kafka: { topics: ['card.application.submitted'], groupId: 'enrichment', topicsSource: ['${app.kafka.topics.application-submitted}'] },
        payload: t('com.demo.cards.enrichment.kafka', 'ApplicationSubmittedEvent'),
        triggers: [
          'REST_OUT:ApplicationClient#getApplication',
          'REST_OUT:ClientProfileClient#searchClient',
          'REST_OUT:ReferenceDataClient#getCurrency',
          'KAFKA_OUT:EnrichedApplicationPublisher#publish:card.application.enriched',
        ],
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ApplicationClient#getApplication',
        handler: 'com.demo.cards.enrichment.client.ApplicationClient#getApplication',
        description: 'Reads the full application',
        client: { name: 'application', url: 'http://application-service:8080', urlSource: '${clients.application.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/card-applications/{applicationId}' },
        params: [path('applicationId')],
        response: t('com.demo.cards.enrichment.client', 'ApplicationDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ClientProfileClient#searchClient',
        handler: 'com.demo.cards.enrichment.client.ClientProfileClient#searchClient',
        description: "Finds the applicant's profile by passport",
        client: { name: 'client-profile', url: 'http://client-profile-service:8080', urlSource: '${clients.client-profile.url}', path: '' },
        http: { method: 'POST', path: '/api/v1/clients/search' },
        request: t('com.demo.cards.enrichment.client', 'ClientSearchRequest'),
        response: t('com.demo.cards.enrichment.client', 'ClientProfileDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ReferenceDataClient#getCurrency',
        handler: 'com.demo.cards.enrichment.client.ReferenceDataClient#getCurrency',
        description: 'Reads currency details',
        client: {
          name: 'reference-data',
          url: 'http://reference-data-service:8080/reference',
          urlSource: '${spring.cloud.openfeign.client.config.reference-data.url}',
          path: '',
        },
        http: { method: 'GET', path: '/api/v1/currencies/{currencyCode}' },
        params: [path('currencyCode')],
        response: t('com.demo.cards.enrichment.client', 'CurrencyDto'),
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:EnrichedApplicationPublisher#publish:card.application.enriched',
        handler: 'com.demo.cards.enrichment.kafka.EnrichedApplicationPublisher#publish',
        line: 21,
        description: 'Hands the enriched application to scoring',
        kafka: { topic: 'card.application.enriched', resolvedBy: 'CONSTANT' },
        payload: t('com.demo.cards.enrichment.kafka', 'ApplicationEnrichedEvent'),
      },
    ],
    schemas: {
      ApplicationSubmittedEvent: obj({ applicationId: str(), productCode: str() }, ['applicationId']),
      ApplicationDto: obj(
        {
          applicationId: str(),
          passportNumber: str(),
          productCode: str(),
          requestedLimit: i64(),
          currency: str(),
          branchCode: str(),
          channel: en(CHANNEL),
        },
        ['applicationId', 'passportNumber'],
      ),
      ClientSearchRequest: obj({ passportNumber: passport() }, ['passportNumber']),
      ClientProfileDto: obj({ clientId: str(), fullName: str(), birthDate: date(), segment: en(SEGMENT) }, ['clientId']),
      CurrencyDto: obj({ code: str(), name: str(), minorUnits: i32() }, ['code']),
      Applicant: obj(
        { clientId: str(), passportNumber: passport(), fullName: fullName(), birthDate: birthDate(), segment: en(SEGMENT) },
        ['birthDate', 'clientId', 'fullName', 'passportNumber'],
      ),
      ApplicationEnrichedEvent: obj(
        {
          applicationId: str(),
          productCode: productCode(),
          requestedLimit: limit(),
          currency: currency(),
          branchCode: branch(),
          channel: en(CHANNEL),
          applicant: ref('Applicant'),
          enrichedAt: dt(),
        },
        ['applicant', 'applicationId', 'currency', 'productCode', 'requestedLimit'],
        'An application with client data, ready for scoring',
      ),
    },
  },
  {
    name: 'scoring-service',
    team: 'Risk',
    description: 'Decides whether to issue the card and with which limit',
    port: 18086,
    pkg: 'com.demo.cards.scoring',
    ops: [
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:EnrichedApplicationListener#onEnriched',
        handler: 'com.demo.cards.scoring.kafka.EnrichedApplicationListener#onEnriched',
        line: 24,
        description: 'Scores the application',
        kafka: { topics: ['card.application.enriched'], groupId: 'scoring-service' },
        payload: t('com.demo.cards.scoring.kafka', 'ApplicationEnrichedEvent'),
        triggers: [
          'REST_OUT:ProductCatalogClient#getProductLimits',
          'REST_OUT:CreditBureauClient#requestCreditReport',
          'KAFKA_OUT:DecisionPublisher#publish:card.decision.made',
        ],
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ProductCatalogClient#getProductLimits',
        handler: 'com.demo.cards.scoring.client.ProductCatalogClient#getProductLimits',
        description: "Reads the product's credit limits",
        client: { name: 'product-catalog', url: 'http://product-catalog-service:8080', urlSource: '${clients.product-catalog.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/product-models/{productCode}' },
        params: [path('productCode')],
        response: t('com.demo.cards.scoring.client', 'ProductLimitsDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:CreditBureauClient#requestCreditReport',
        handler: 'com.demo.cards.scoring.client.CreditBureauClient#requestCreditReport',
        description: "Requests the applicant's credit history",
        client: { name: 'credit-bureau', url: 'https://api.credit-bureau.example', urlSource: '${clients.credit-bureau.url}', path: '' },
        http: { method: 'POST', path: '/v2/credit-reports' },
        request: t('com.demo.cards.scoring.client', 'CreditReportRequest'),
        response: t('com.demo.cards.scoring.client', 'CreditReportResponse'),
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:DecisionPublisher#publish:card.decision.made',
        handler: 'com.demo.cards.scoring.kafka.DecisionPublisher#publish',
        line: 28,
        description: 'Publishes the scoring decision',
        kafka: { topic: 'card.decision.made', resolvedBy: 'CONFIG_PROPERTIES', topicSource: '${scoring.kafka.topics.decision-made}' },
        payload: t('com.demo.cards.scoring.kafka', 'DecisionEvent'),
      },
    ],
    schemas: {
      Applicant: obj({ clientId: str(), passportNumber: str(), fullName: str(), birthDate: date() }, ['clientId', 'passportNumber']),
      ApplicationEnrichedEvent: obj(
        { applicationId: str(), productCode: str(), requestedLimit: i64(), currency: str(), applicant: ref('Applicant') },
        ['applicant', 'applicationId'],
      ),
      ProductLimitsDto: obj(
        {
          code: str(),
          creditLimitMin: i64(),
          maxCreditLimit: i64({ description: 'Largest credit limit the product allows' }),
        },
        ['maxCreditLimit'],
        'Limits of a card product',
      ),
      CreditReportRequest: obj(
        { passportNumber: passport(), fullName: fullName(), birthDate: birthDate(), purpose: en(['CARD_ISSUE']) },
        ['birthDate', 'fullName', 'passportNumber', 'purpose'],
      ),
      CreditReportResponse: obj(
        {
          reportId: str(),
          score: i32({ minimum: 300, maximum: 850, example: 712 }),
          riskClass: en(['A', 'B', 'C', 'D', 'E']),
          activeLoans: i32({ minimum: 0 }),
        },
        ['reportId', 'score'],
      ),
      DecisionEvent: obj(
        {
          applicationId: str(),
          clientId: str(),
          productCode: productCode(),
          decision: en(DECISION),
          approvedLimit: limit('Approved limit; 0 when declined'),
          currency: currency(),
          branchCode: branch(),
          decidedAt: dt(),
        },
        ['applicationId', 'clientId', 'decidedAt', 'decision', 'productCode'],
        'A scoring decision',
      ),
    },
  },
  {
    name: 'card-account-service',
    team: 'Cards Core',
    description: 'Opens card accounts and manages card status',
    port: 18087,
    pkg: 'com.demo.cards.account',
    ops: [
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/cards/{cardId}',
        handler: 'com.demo.cards.account.web.CardController#getCard',
        line: 29,
        http: { method: 'GET', path: '/api/v1/cards/{cardId}' },
        params: [path('cardId')],
        response: t('com.demo.cards.account.api', 'CardView'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/cards/{cardId}/emboss-data',
        handler: 'com.demo.cards.account.web.CardController#getEmbossData',
        line: 35,
        description: 'Read what to emboss on a card',
        http: { method: 'GET', path: '/api/v1/cards/{cardId}/emboss-data' },
        params: [path('cardId')],
        response: t('com.demo.cards.account.api', 'EmbossData'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:POST /ui/api/v1/cards/{cardId}/block',
        handler: 'com.demo.cards.account.web.CardUiController#block',
        line: 31,
        description: 'Block a card from the mobile app',
        http: { method: 'POST', path: '/ui/api/v1/cards/{cardId}/block' },
        params: [path('cardId')],
        request: t('com.demo.cards.account.api', 'BlockCardRequest'),
        response: t('com.demo.cards.account.api', 'BlockCardResponse'),
        triggers: ['KAFKA_OUT:CardStatusPublisher#publishStatusChanged:card.status.changed'],
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ProductCatalogClient#getProductModel',
        handler: 'com.demo.cards.account.client.ProductCatalogClient#getProductModel',
        description: 'Reads product settings for the new account',
        client: { name: 'product-catalog', url: 'http://product-catalog-service:8080', urlSource: '${clients.product-catalog.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/product-models/{productCode}' },
        params: [path('productCode')],
        response: t('com.demo.cards.account.client', 'ProductModelDto'),
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:DecisionListener#onDecision',
        handler: 'com.demo.cards.account.kafka.DecisionListener#onDecision',
        line: 27,
        description: 'Opens a card account for an approved application',
        kafka: { topics: ['card.decision.made'], groupId: 'card-account-decisions', topicsSource: ['${app.kafka.topics.decision-made}'] },
        payload: t('com.demo.cards.account.kafka', 'DecisionEvent'),
        triggers: [
          'REST_OUT:ProductCatalogClient#getProductModel',
          'KAFKA_OUT:AccountEventsPublisher#publishAccountOpened:card.account.opened',
          'KAFKA_OUT:CardAuditPublisher#publish:unresolved-1',
        ],
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:AccountEventsPublisher#publishAccountOpened:card.account.opened',
        handler: 'com.demo.cards.account.kafka.AccountEventsPublisher#publishAccountOpened',
        line: 26,
        description: 'Announces a newly opened card account',
        kafka: { topic: 'card.account.opened', resolvedBy: 'BEAN_FIELD', topicSource: '${app.kafka.topics.account-opened}' },
        payload: t('com.demo.cards.account.kafka', 'AccountOpenedEvent'),
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:CardAuditPublisher#publish:unresolved-1',
        handler: 'com.demo.cards.account.audit.CardAuditPublisher#publish',
        line: 27,
        description: 'Writes an audit record per region',
        kafka: { resolvedBy: 'UNRESOLVED' },
        payload: t('com.demo.cards.account.audit', 'AuditEvent'),
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:CardStatusPublisher#publishStatusChanged:card.status.changed',
        handler: 'com.demo.cards.account.kafka.CardStatusPublisher#publishStatusChanged',
        line: 30,
        description: 'Announces a card status change',
        kafka: { topic: 'card.status.changed', resolvedBy: 'STATIC_FIELD' },
        payload: t('com.demo.cards.account.kafka', 'CardStatusChangedEvent'),
      },
    ],
    schemas: {
      CardView: obj(
        {
          cardId: str(),
          accountId: str(),
          maskedPan: str({ pattern: '^\\d{6}\\*{6}\\d{4}$', example: '427683******1234' }),
          status: en(CARD_STATUS),
          productCode: str(),
          expiryDate: str({ pattern: '^(0[1-9]|1[0-2])/\\d{2}$', example: '12/29' }),
        },
        ['cardId', 'status'],
      ),
      EmbossData: obj(
        {
          cardId: str(),
          pan: str({ pattern: '^\\d{16}$', description: 'Card number' }),
          cardholderName: str({ pattern: '^[A-Z ]{2,26}$', description: 'Name embossed on the card', example: 'IVAN PETROV' }),
          expiryDate: str({ pattern: '^(0[1-9]|1[0-2])/\\d{2}$', example: '12/29' }),
          productCode: str(),
          branchCode: branch(),
        },
        ['branchCode', 'cardId', 'cardholderName', 'expiryDate', 'pan', 'productCode'],
        'What to emboss on a card',
      ),
      BlockCardRequest: obj(
        { reason: en(BLOCK_REASON, { description: 'Why the client blocks the card' }), comment: str({ maxLength: 200 }) },
        ['reason'],
      ),
      BlockCardResponse: obj({ cardId: str(), status: en(CARD_STATUS), blockedAt: dt() }, ['blockedAt', 'cardId', 'status']),
      ProductModelDto: obj({ code: str(), paymentSystem: en(PAYMENT), validityYears: i32(), plasticDesignCode: str() }, ['code']),
      DecisionEvent: obj(
        {
          applicationId: str(),
          clientId: str(),
          productCode: str(),
          decision: en(DECISION),
          approvedLimit: i64(),
          currency: str(),
          branchCode: str(),
        },
        ['applicationId', 'decision'],
      ),
      AccountOpenedEvent: obj(
        { accountId: str(), cardId: str(), applicationId: str(), clientId: str(), productCode: str(), branchCode: str(), openedAt: dt() },
        ['accountId', 'cardId', 'openedAt'],
        'A new card account',
      ),
      AuditEvent: obj({ cardId: str(), action: str(), actor: str(), at: dt() }, ['action', 'at', 'cardId']),
      CardStatusChangedEvent: obj(
        { cardId: str(), clientId: str(), status: en(CARD_STATUS), reason: en(BLOCK_REASON), changedAt: dt() },
        ['cardId', 'changedAt', 'clientId', 'status'],
      ),
    },
  },
  {
    name: 'embossing-service',
    team: 'Card Production',
    description: 'Builds embossing files from opened card accounts',
    port: 18088,
    pkg: 'com.demo.cards.embossing',
    ops: [
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:GET /api/v1/emboss-batches/{batchId}',
        handler: 'com.demo.cards.embossing.web.EmbossBatchController#getBatch',
        line: 24,
        description: 'Read an emboss batch',
        http: { method: 'GET', path: '/api/v1/emboss-batches/{batchId}' },
        params: [path('batchId')],
        response: t('com.demo.cards.embossing.api', 'EmbossBatch'),
        triggers: [],
      },
      {
        kind: 'REST_IN',
        operationId: 'REST_IN:POST /internal/admin/emboss-batches/{batchId}/regenerate',
        handler: 'com.demo.cards.embossing.web.EmbossAdminController#regenerate',
        line: 22,
        description: 'Rebuilds an emboss file',
        technical: true,
        http: { method: 'POST', path: '/internal/admin/emboss-batches/{batchId}/regenerate' },
        params: [path('batchId')],
        triggers: [
          'REST_OUT:CardAccountClient#getEmbossData',
          'REST_OUT:ProductCatalogClient#getProductModel',
          'KAFKA_OUT:EmbossFilePublisher#publish:card.emboss.file-ready',
        ],
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:CardAccountClient#getEmbossData',
        handler: 'com.demo.cards.embossing.client.CardAccountClient#getEmbossData',
        description: 'Reads the card data to emboss',
        client: { name: 'card-account', url: 'http://card-account-service:8080', urlSource: '${clients.card-account.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/cards/{cardId}/emboss-data' },
        params: [path('cardId')],
        response: t('com.demo.cards.embossing.client', 'EmbossDataDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ProductCatalogClient#getProductModel',
        handler: 'com.demo.cards.embossing.client.ProductCatalogClient#getProductModel',
        description: 'Reads the plastic design of the product',
        client: { name: 'product-catalog', url: 'http://product-catalog-service:8080', urlSource: '${clients.product-catalog.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/product-models/{productCode}' },
        params: [path('productCode')],
        response: t('com.demo.cards.embossing.client', 'ProductModelDto'),
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:AccountOpenedListener#onAccountOpened',
        handler: 'com.demo.cards.embossing.kafka.AccountOpenedListener#onAccountOpened',
        line: 23,
        description: 'Queues a new card for the nightly emboss batch',
        kafka: { topics: ['card.account.opened'], groupId: 'embossing-service', topicsSource: ['${app.kafka.topics.account-opened}'] },
        payload: t('com.demo.cards.embossing.kafka', 'AccountOpenedEvent'),
        triggers: [],
      },
      {
        kind: 'SCHEDULED',
        operationId: 'SCHEDULED:EmbossBatchJob#buildNightlyBatch',
        handler: 'com.demo.cards.embossing.job.EmbossBatchJob#buildNightlyBatch',
        line: 31,
        description: 'Builds the nightly emboss file from queued cards',
        schedule: { cron: '0 0 2 * * *', source: '${embossing.batch-cron:0 0 2 * * *}' },
        triggers: [
          'REST_OUT:CardAccountClient#getEmbossData',
          'REST_OUT:ProductCatalogClient#getProductModel',
          'KAFKA_OUT:EmbossFilePublisher#publish:card.emboss.file-ready',
        ],
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:EmbossFilePublisher#publish:card.emboss.file-ready',
        handler: 'com.demo.cards.embossing.kafka.EmbossFilePublisher#publish',
        line: 25,
        description: 'Announces a ready emboss file',
        kafka: { topic: 'card.emboss.file-ready', resolvedBy: 'BEAN_FIELD', topicSource: '${app.kafka.topics.emboss-file-ready}' },
        payload: t('com.demo.cards.embossing.kafka', 'EmbossFileReadyEvent'),
      },
    ],
    schemas: {
      EmbossBatchCard: obj({ cardId: str(), productCode: str(), plasticDesignCode: str(), branchCode: str() }, ['cardId']),
      EmbossBatch: obj(
        {
          batchId: str(),
          status: en(BATCH_STATUS),
          createdAt: dt(),
          cardCount: i32({ minimum: 0, maximum: 10000 }),
          cards: arr(ref('EmbossBatchCard'), { maxItems: 10000 }),
        },
        ['batchId', 'cardCount', 'status'],
        'Cards embossed together in one file',
      ),
      EmbossDataDto: obj(
        { cardId: str(), pan: str(), cardholderName: str(), expiryDate: str(), productCode: str(), branchCode: str() },
        ['cardId', 'pan'],
      ),
      ProductModelDto: obj({ code: str(), plasticDesignCode: str(), paymentSystem: en(PAYMENT) }, ['code']),
      AccountOpenedEvent: obj({ cardId: str(), productCode: str(), branchCode: str() }, ['cardId']),
      EmbossFileReadyEvent: obj(
        {
          batchId: str(),
          fileName: str({ pattern: '^EMB_\\d{8}_\\d{3}\\.dat$', example: 'EMB_20261218_001.dat' }),
          cardCount: i32({ minimum: 1 }),
          plasticDesignCode: str(),
          branchCode: branch(),
          createdAt: dt(),
        },
        ['batchId', 'cardCount', 'fileName'],
      ),
    },
  },
  {
    name: 'card-production-service',
    team: 'Card Production',
    description: 'Orders plastics from the vendor and tracks production',
    port: 18089,
    pkg: 'com.demo.cards.production',
    ops: [
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:EmbossFileReadyListener#onFileReady',
        handler: 'com.demo.cards.production.kafka.EmbossFileReadyListener#onFileReady',
        line: 22,
        description: 'Orders plastics for a new emboss file',
        kafka: { topics: ['card.emboss.file-ready'], groupId: 'card-production-service', topicsSource: ['${app.kafka.topics.emboss-file-ready}'] },
        payload: t('com.demo.cards.production.kafka', 'EmbossFileReadyEvent'),
        triggers: [
          'REST_OUT:EmbossingClient#getBatch',
          'REST_OUT:ReferenceDataClient#getDeliveryAddress',
          'REST_OUT:PlasticVendorClient#createOrder',
        ],
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:EmbossingClient#getBatch',
        handler: 'com.demo.cards.production.client.EmbossingClient#getBatch',
        description: 'Reads the batch contents',
        client: { name: 'embossing', url: 'http://embossing-service:8080', urlSource: '${clients.embossing.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/emboss-batches/{batchId}' },
        params: [path('batchId')],
        response: t('com.demo.cards.production.client', 'EmbossBatchDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ReferenceDataClient#getDeliveryAddress',
        handler: 'com.demo.cards.production.client.ReferenceDataClient#getDeliveryAddress',
        description: 'Reads where to deliver the plastics',
        client: { name: 'reference-data', url: 'http://reference-data-service:8080/reference', urlSource: '${clients.reference-data.url}', path: '' },
        http: { method: 'GET', path: '/api/v1/branches/{branchCode}/delivery-address' },
        params: [path('branchCode')],
        response: t('com.demo.cards.production.client', 'DeliveryAddressDto'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:PlasticVendorClient#createOrder',
        handler: 'com.demo.cards.production.client.PlasticVendorClient#createOrder',
        description: 'Orders plastics from the vendor',
        client: { name: 'plastic-vendor', url: 'https://orders.plastic-vendor.example', urlSource: '${clients.plastic-vendor.url}', path: '' },
        http: { method: 'POST', path: '/api/orders' },
        request: t('com.demo.cards.production.client', 'PlasticOrderRequest'),
        response: t('com.demo.cards.production.client', 'PlasticOrderResponse'),
      },
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:PlasticVendorClient#getOrderStatus',
        handler: 'com.demo.cards.production.client.PlasticVendorClient#getOrderStatus',
        description: 'Checks the vendor order status',
        client: { name: 'plastic-vendor', url: 'https://orders.plastic-vendor.example', urlSource: '${clients.plastic-vendor.url}', path: '' },
        http: { method: 'GET', path: '/api/orders/{orderId}/status' },
        params: [path('orderId')],
        response: t('com.demo.cards.production.client', 'PlasticOrderStatus'),
      },
      {
        kind: 'SCHEDULED',
        operationId: 'SCHEDULED:VendorStatusPoller#pollVendorStatuses',
        handler: 'com.demo.cards.production.job.VendorStatusPoller#pollVendorStatuses',
        line: 29,
        description: 'Polls the vendor for order status',
        schedule: { fixedDelay: 'PT5M', source: '${production.poll-interval:PT5M}' },
        triggers: [
          'REST_OUT:PlasticVendorClient#getOrderStatus',
          'KAFKA_OUT:ProductionStatusPublisher#publish:card.production.status-changed',
        ],
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:ProductionStatusPublisher#publish:card.production.status-changed',
        handler: 'com.demo.cards.production.kafka.ProductionStatusPublisher#publish',
        line: 24,
        description: 'Announces a production status change',
        kafka: {
          topic: 'card.production.status-changed',
          resolvedBy: 'BEAN_FIELD',
          topicSource: '${app.kafka.topics.production-status:card.production.status-changed}',
        },
        payload: t('com.demo.cards.production.kafka', 'ProductionStatusChangedEvent'),
      },
    ],
    schemas: {
      EmbossFileReadyEvent: obj(
        { batchId: str(), fileName: str(), cardCount: i32(), plasticDesignCode: str(), branchCode: str() },
        ['batchId', 'fileName'],
      ),
      EmbossBatchCardDto: obj({ cardId: str(), plasticDesignCode: str(), branchCode: str() }, ['cardId']),
      EmbossBatchDto: obj(
        { batchId: str(), status: en(BATCH_STATUS), cardCount: i32(), cards: arr(ref('EmbossBatchCardDto')) },
        ['batchId'],
      ),
      DeliveryAddressDto: obj({ branchCode: str(), addressLine: str(), postalCode: str({ pattern: '^\\d{6}$' }) }, ['addressLine', 'branchCode']),
      PlasticOrderRequest: obj(
        {
          batchId: str(),
          cardCount: i32({ minimum: 1, maximum: 10000 }),
          plasticDesignCode: str({ pattern: '^PD-\\d{3}$' }),
          branchCode: branch(),
        },
        ['batchId', 'branchCode', 'cardCount', 'plasticDesignCode'],
        'A plastics order (the embossing file itself goes by SFTP)',
      ),
      PlasticOrderResponse: obj({ orderId: str(), acceptedAt: dt() }, ['orderId']),
      PlasticOrderStatus: obj({ orderId: str(), status: en(PRODUCTION), updatedAt: dt() }, ['orderId', 'status']),
      ProductionStatusChangedEvent: obj(
        { orderId: str(), batchId: str(), status: en(PRODUCTION), cardCount: i32(), changedAt: dt() },
        ['batchId', 'changedAt', 'orderId', 'status'],
      ),
    },
  },
  {
    name: 'notification-service',
    team: 'Communications',
    description: 'Tells clients what happens with their application and card',
    port: 18090,
    pkg: 'com.demo.cards.notification',
    ops: [
      {
        kind: 'REST_OUT',
        operationId: 'REST_OUT:ClientProfileClient#getContacts',
        handler: 'com.demo.cards.notification.client.ClientProfileClient#getContacts',
        description: 'Reads how to reach the client',
        client: { name: 'client-profile-service', path: '' },
        http: { method: 'GET', path: '/api/v1/clients/{clientId}/contacts' },
        params: [path('clientId')],
        response: t('com.demo.cards.notification.client', 'ClientContactsDto'),
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:NotificationListeners#onDecision',
        handler: 'com.demo.cards.notification.kafka.NotificationListeners#onDecision',
        line: 31,
        description: 'Tells the client about the decision',
        kafka: { topics: ['card.decision.made'], groupId: 'notification-service', topicsSource: ['${app.kafka.topics.decision-made}'] },
        payload: t('com.demo.cards.notification.kafka', 'DecisionNotificationEvent'),
        triggers: ['REST_OUT:ClientProfileClient#getContacts', 'KAFKA_OUT:NotificationPublisher#publishSent:client.notification.sent'],
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:NotificationListeners#onProductionStatus',
        handler: 'com.demo.cards.notification.kafka.NotificationListeners#onProductionStatus',
        line: 37,
        description: 'Tells the client their card is on its way',
        kafka: {
          topics: ['card.production.status-changed'],
          groupId: 'notification-service',
          topicsSource: ['${app.kafka.topics.production-status:card.production.status-changed}'],
        },
        payload: t('com.demo.cards.notification.kafka', 'ProductionStatusNotificationEvent'),
        triggers: ['REST_OUT:ClientProfileClient#getContacts', 'KAFKA_OUT:NotificationPublisher#publishSent:client.notification.sent'],
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:NotificationListeners#onCardStatus',
        handler: 'com.demo.cards.notification.kafka.NotificationListeners#onCardStatus',
        line: 43,
        description: 'Confirms a card status change to the client',
        kafka: { topics: ['card.status.changed'], groupId: 'notification-service', topicsSource: ['${app.kafka.topics.card-status}'] },
        payload: t('com.demo.cards.notification.kafka', 'CardStatusNotificationEvent'),
        triggers: ['REST_OUT:ClientProfileClient#getContacts', 'KAFKA_OUT:NotificationPublisher#publishSent:client.notification.sent'],
      },
      {
        kind: 'KAFKA_IN',
        operationId: 'KAFKA_IN:NotificationListeners#onContactsChanged',
        handler: 'com.demo.cards.notification.kafka.NotificationListeners#onContactsChanged',
        line: 49,
        description: 'Confirms new contact details to the client',
        kafka: { topics: ['client.contacts.changed'], groupId: 'notification-service', topicsSource: ['${app.kafka.topics.contacts-changed}'] },
        payload: t('com.demo.cards.notification.kafka', 'ContactsChangedEvent'),
        triggers: ['REST_OUT:ClientProfileClient#getContacts', 'KAFKA_OUT:NotificationPublisher#publishSent:client.notification.sent'],
      },
      {
        kind: 'KAFKA_OUT',
        operationId: 'KAFKA_OUT:NotificationPublisher#publishSent:client.notification.sent',
        handler: 'com.demo.cards.notification.kafka.NotificationPublisher#publishSent',
        line: 22,
        description: 'Records that a notification went out',
        kafka: { topic: 'client.notification.sent', resolvedBy: 'CONSTANT' },
        payload: t('com.demo.cards.notification.kafka', 'NotificationSentEvent'),
      },
    ],
    schemas: {
      ClientContactsDto: obj({ clientId: str(), phone: str(), email: str(), preferredChannel: str() }, ['clientId']),
      DecisionNotificationEvent: obj(
        { applicationId: str(), clientId: str(), decision: str(), clientPhone: str({ nullable: true }) },
        ['applicationId', 'clientId', 'decision'],
      ),
      ProductionStatusNotificationEvent: obj({ batchId: str(), status: str(), orderId: str({ nullable: true }) }, ['batchId', 'status']),
      CardStatusNotificationEvent: obj({ cardId: str(), clientId: str(), status: str() }, ['cardId', 'clientId', 'status']),
      ContactsChangedEvent: obj({ clientId: str(), phone: str({ nullable: true }), email: str({ nullable: true }) }, ['clientId']),
      NotificationSentEvent: obj(
        {
          notificationId: str(),
          clientId: str(),
          channel: en(['SMS', 'PUSH', 'EMAIL']),
          template: str({ example: 'decision-approved' }),
          sentAt: dt(),
        },
        ['channel', 'clientId', 'notificationId', 'sentAt'],
      ),
    },
  },
];

export const PRESETS: { id: string; name: string; description?: string; entry: PresetEntry }[] = [
  {
    id: 'card-issue',
    name: 'Card issue: from application to plastic',
    description:
      'A client applies in the app; the application is enriched and scored, the card account is opened, embossed and produced, and the client is notified.',
    entry: { service: 'application-service', method: 'POST', path: '/ui/api/v1/card-applications' },
  },
  {
    id: 'card-block',
    name: 'Card block from the mobile app',
    entry: { service: 'card-account-service', method: 'POST', path: '/ui/api/v1/cards/{cardId}/block' },
  },
  {
    id: 'emboss-production',
    name: 'Embossing and production',
    entry: { topic: 'card.account.opened' },
  },
];

export const SENSITIVE_PATTERNS = [
  /^pan$/i,
  /card.?number/i,
  /^(cvv|cvc)$/i,
  /passport/i,
  /snils/i,
  /^inn$/i,
  /birth.?date|date.?of.?birth/i,
  /phone/i,
  /e.?mail/i,
  /(full|first|last|middle).?name|cardholder.?name/i,
];
