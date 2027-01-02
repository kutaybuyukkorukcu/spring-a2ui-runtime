import { basicCatalog } from '@a2ui/web_core/catalogs/basic/v1';
import {
  AgentToRendererMessageSchema,
  type AgentToRendererMessage,
  type DeleteSurfaceMessage,
  type OutboundMessageListener,
  type RendererCapabilities,
  type UpdateDataModelMessage,
} from '@a2ui/web_core/v1_0';

export interface StreamUtilizationEvent {
  type: string;
  data: unknown;
}

export interface StreamContext {
  intent?: string;
  instructions?: string;
}

interface A2UiSurfaceRequest {
  content: string;
  context?: StreamContext;
  metadata: {
    a2uiRendererCapabilities: RendererCapabilities | {
      '1.0': {
        supportedCatalogIds: string[];
      };
    };
  };
}

export interface RendererCapabilitiesSource {
  getRendererCapabilities?: (options: { versions: ['1.0'] }) => RendererCapabilities;
}

function rendererCapabilitiesMetadata(
  processor?: RendererCapabilitiesSource,
): A2UiSurfaceRequest['metadata'] {
  const capabilities =
    processor && typeof processor.getRendererCapabilities === 'function'
      ? processor.getRendererCapabilities({ versions: ['1.0'] })
      : {
          '1.0': {
            supportedCatalogIds: [basicCatalog.id],
          },
        };
  return { a2uiRendererCapabilities: capabilities };
}

export type SurfaceKind = 'assembled' | 'composed';

export type DemoStepKind = 'assembled' | 'composed' | 'action';

export interface DemoStep {
  id: string;
  label: string;
  kind: DemoStepKind;
  caption?: string;
}

export interface DemoSurface {
  recordId: string;
  step: string;
  caption: string;
  messages: AgentToRendererMessage[];
}

export interface DemoRecord {
  id: string;
  title: string;
  kind: 'known' | 'unknown';
  flags: string[];
  surfaceKind: SurfaceKind;
  caption: string;
  content?: string;
  instructions?: string;
  /** Case-known facts the host seeds after compose so submit_change context resolves. */
  dataModelSeeds?: Record<string, string>;
}

export interface LedgerEntry {
  id: string;
  status: string;
  service?: string;
  changeType?: string;
}

export interface DemoInfo {
  productName: string;
  generationMode: 'template' | 'dynamic';
  storyTitle: string;
  storyBlurb: string;
  slotLabel: string;
  steps: DemoStep[];
  records: DemoRecord[];
  ledger: LedgerEntry[];
}

export interface ActionResultPayload {
  action?: string;
  status?: string;
  changeId?: string;
  service?: string;
  changeType?: string;
  summary?: string;
  recordId?: string;
  nextStep?: string;
}

/** Renderer→agent envelopes the processor posts. Error envelopes stay on the page. */
export type RendererToAgentEnvelope = Exclude<
  Parameters<OutboundMessageListener>[0],
  { readonly error: unknown }
>;

const AGENT_TO_RENDERER_EVENTS = new Set([
  'createSurface',
  'updateComponents',
  'updateDataModel',
  'deleteSurface',
  'callRendererFunction',
  'agentFunctionResponse',
]);

export function parseAgentToRendererMessage(value: unknown): AgentToRendererMessage {
  const parsed = AgentToRendererMessageSchema.safeParse(value);
  if (!parsed.success) {
    const detail = parsed.error.issues.map((issue) => issue.message).join('; ');
    throw new Error(detail || 'Invalid A2UI message');
  }
  return parsed.data;
}

export function parseAgentToRendererMessages(value: unknown): AgentToRendererMessage[] {
  if (!Array.isArray(value)) {
    throw new Error('A2UI response was not a list of messages');
  }
  return value.map((item) => parseAgentToRendererMessage(item));
}

export function deleteSurfaceMessage(surfaceId: string): DeleteSurfaceMessage {
  const message = {
    version: '1.0',
    deleteSurface: { surfaceId },
  } satisfies DeleteSurfaceMessage;
  return message;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function readString(record: Record<string, unknown>, key: string): string | undefined {
  const value = record[key];
  return typeof value === 'string' ? value : undefined;
}

function readErrorMessage(body: unknown, status: number): string {
  if (isRecord(body)) {
    const error = readString(body, 'error');
    if (error) {
      const code = readString(body, 'code');
      return code ? `${code}: ${error}` : error;
    }
  }
  return `Action failed: ${status}`;
}

function isDemoInfo(value: unknown): value is DemoInfo {
  return isRecord(value) && Array.isArray(value.records) && typeof value.productName === 'string';
}

export async function fetchDemoInfo(): Promise<DemoInfo> {
  const response = await fetch('/api/demo/info');
  if (!response.ok) {
    throw new Error(`Failed to load demo info: ${response.status}`);
  }
  const body: unknown = await response.json();
  if (!isDemoInfo(body)) {
    throw new Error('Demo info response did not match the workspace shape');
  }
  return body;
}

export async function fetchDemoSurface(recordId: string): Promise<DemoSurface> {
  const response = await fetch(`/api/demo/records/${encodeURIComponent(recordId)}/open`);
  if (!response.ok) {
    throw new Error(`Failed to open record: ${response.status}`);
  }
  const body: unknown = await response.json();
  if (!isRecord(body)) {
    throw new Error('Record open response was not an object');
  }
  const recordIdValue = readString(body, 'recordId');
  const step = readString(body, 'step');
  const caption = readString(body, 'caption');
  if (!recordIdValue || !step || !caption) {
    throw new Error('Record open response was missing recordId, step, or caption');
  }
  return {
    recordId: recordIdValue,
    step,
    caption,
    messages: parseAgentToRendererMessages(body.messages),
  };
}

export async function streamSurface(
  content: string,
  onMessage: (message: AgentToRendererMessage) => void,
  onError: (error: string) => void,
  onUtilizationEvent?: (event: StreamUtilizationEvent) => void,
  context?: StreamContext,
  processor?: RendererCapabilitiesSource,
): Promise<void> {
  const request: A2UiSurfaceRequest = {
    content,
    context,
    metadata: rendererCapabilitiesMetadata(processor),
  };

  const response = await fetch('/a2ui/surface/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-A2UI-Request-Id': crypto.randomUUID(),
    },
    body: JSON.stringify(request),
  });

  if (!response.ok) {
    const errorBody: unknown = await response.json().catch(() => null);
    throw new Error(readErrorMessage(errorBody, response.status));
  }

  const reader = response.body?.getReader();
  if (!reader) throw new Error('No response body');

  const decoder = new TextDecoder();
  let buffer = '';
  let currentEventType = '';

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;

    buffer += decoder.decode(value, { stream: true });
    const lines = buffer.split('\n');
    buffer = lines.pop() || '';

    for (const line of lines) {
      const trimmed = line.trim();
      if (!trimmed) continue;

      if (trimmed.startsWith('event:')) {
        currentEventType = trimmed.slice(6).trim();
        continue;
      }

      if (trimmed.startsWith('data:')) {
        const data = trimmed.slice(5).trim();
        if (data === '[DONE]') return;

        if (currentEventType === 'error') {
          try {
            const parsed: unknown = JSON.parse(data);
            if (isRecord(parsed)) {
              onError(readString(parsed, 'error') || readString(parsed, 'errorCode') || 'Stream error');
            } else {
              onError(`Stream error: ${data}`);
            }
          } catch {
            onError(`Stream error: ${data}`);
          }
          return;
        }

        try {
          const parsed: unknown = JSON.parse(data);
          if (AGENT_TO_RENDERER_EVENTS.has(currentEventType)) {
            try {
              onMessage(parseAgentToRendererMessage(parsed));
            } catch (processingError) {
              const detail = processingError instanceof Error ? processingError.message : String(processingError);
              onError(`Invalid A2UI message from server: ${detail}`);
            }
          } else if (onUtilizationEvent && currentEventType) {
            onUtilizationEvent({ type: currentEventType, data: parsed });
          }
        } catch {
          onError(`Failed to parse SSE JSON: ${data}`);
        }
      }
    }
  }
}

export interface ActionsTransportMetadata {
  a2uiRendererDataModel: Record<string, unknown>;
}

export async function postRendererToAgent(
  envelope: RendererToAgentEnvelope,
  metadata?: ActionsTransportMetadata,
): Promise<AgentToRendererMessage[]> {
  const payload = metadata ? { ...envelope, metadata } : envelope;
  const response = await fetch('/a2ui/actions', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-A2UI-Request-Id': crypto.randomUUID(),
    },
    body: JSON.stringify(payload),
  });
  const body: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    throw new Error(readErrorMessage(body, response.status));
  }
  return parseAgentToRendererMessages(body);
}

export function extractActionResult(
  messages: readonly AgentToRendererMessage[],
): ActionResultPayload | null {
  for (const message of messages) {
    if (!('updateDataModel' in message)) continue;
    const update = message.updateDataModel;
    if (update.path !== '/actionResult' || !isRecord(update.value)) continue;
    return {
      action: readString(update.value, 'action'),
      status: readString(update.value, 'status'),
      changeId: readString(update.value, 'changeId'),
      service: readString(update.value, 'service'),
      changeType: readString(update.value, 'changeType'),
      summary: readString(update.value, 'summary'),
      recordId: readString(update.value, 'recordId'),
      nextStep: readString(update.value, 'nextStep'),
    };
  }
  return null;
}

/** Apply host-provided case facts without wiping fields the user may already have typed. */
export function applyDataModelSeeds(
  seeds: Record<string, string>,
  surfaceId = 'main',
): UpdateDataModelMessage[] {
  return Object.entries(seeds).map(([key, value]) => {
    const message = {
      version: '1.0',
      updateDataModel: {
        surfaceId,
        path: `/${key}`,
        value,
      },
    } satisfies UpdateDataModelMessage;
    return message;
  });
}
