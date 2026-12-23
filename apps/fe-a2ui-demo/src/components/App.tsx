import { useCallback, useEffect, useRef, useState } from 'react';
import { A2uiSurface, MarkdownContext, type ReactCatalogComponent } from '@a2ui/react';
import { renderMarkdown } from '@a2ui/markdown-it';
import { MessageProcessor, type SurfaceModel } from '@a2ui/web_core';
import { basicCatalog } from '@a2ui/web_core/catalogs/basic/v1';
import type { AgentToRendererMessage, OutboundMessageListener } from '@a2ui/web_core/v1_0';
import {
  streamSurface,
  postRendererToAgent,
  fetchDemoInfo,
  fetchDemoSurface,
  extractActionResult,
  applyDataModelSeeds,
  deleteSurfaceMessage,
  type RendererToAgentEnvelope,
  type StreamUtilizationEvent,
  type DemoInfo,
  type DemoRecord,
  type LedgerEntry,
  type ActionResultPayload,
} from '../services/api';

type DemoSurfaceModel = SurfaceModel<ReactCatalogComponent>;

function isRawPayload(text: string | null): boolean {
  if (!text) return true;
  const trimmed = text.trim();
  return trimmed.startsWith('{') || trimmed.startsWith('[');
}

function ledgerFromAction(result: ActionResultPayload | null): LedgerEntry | null {
  if (!result?.changeId || !result.status) return null;
  const status = result.status === 'approved' || result.status === 'rejected'
    ? result.status.toUpperCase()
    : result.status;
  return {
    id: result.changeId,
    status,
    service: result.service,
    changeType: result.changeType,
  };
}

function mergeLedger(current: LedgerEntry[], incoming: LedgerEntry): LedgerEntry[] {
  const rest = current.filter((row) => row.id !== incoming.id);
  return [incoming, ...rest];
}

function isRendererToAgentEnvelope(
  message: Parameters<OutboundMessageListener>[0],
): message is RendererToAgentEnvelope {
  return !('error' in message);
}

export function App() {
  const outboundRef = useRef<OutboundMessageListener>(async () => {});
  const processorRef = useRef<MessageProcessor<ReactCatalogComponent> | null>(null);
  if (processorRef.current === null) {
    processorRef.current = new MessageProcessor(
      [basicCatalog],
      undefined,
      {
        version: '1.0',
        unifiedOutbound: true,
        outboundListener: (message) => outboundRef.current(message),
      },
    );
  }
  const processor = processorRef.current;

  const [demoInfo, setDemoInfo] = useState<DemoInfo | null>(null);
  const [demoInfoError, setDemoInfoError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [slotCaption, setSlotCaption] = useState<string | null>(null);
  const [runStatus, setRunStatus] = useState<string | null>(null);
  const [toolProgress, setToolProgress] = useState<string | null>(null);
  const [ledger, setLedger] = useState<LedgerEntry[]>([]);
  const [surfaces, setSurfaces] = useState<DemoSurfaceModel[]>(() =>
    Array.from(processor.model.surfacesMap.values()),
  );
  const [currentStep, setCurrentStep] = useState<string | null>(null);
  const selectedIdRef = useRef<string | null>(null);
  const demoInfoRef = useRef<DemoInfo | null>(null);
  const composeRecordRef = useRef<(record: DemoRecord) => Promise<void>>(async () => {});

  const syncSurfaces = useCallback(() => {
    setSurfaces(Array.from(processor.model.surfacesMap.values()));
  }, [processor]);

  const applyMessages = useCallback((messages: readonly AgentToRendererMessage[], replace: boolean) => {
    if (replace) {
      const ids = Array.from(processor.model.surfacesMap.keys());
      if (ids.length > 0) {
        processor.processMessages(ids.map((surfaceId) => deleteSurfaceMessage(surfaceId)));
      }
    }
    if (messages.length > 0) {
      processor.processMessages(messages);
    }
    syncSurfaces();
  }, [processor, syncSurfaces]);

  const refreshLedger = useCallback(async () => {
    try {
      const info = await fetchDemoInfo();
      setLedger(info.ledger ?? []);
    } catch {
      // Host page already has the last action result; skip a failed refresh.
    }
  }, []);

  outboundRef.current = async (message) => {
    if (!isRendererToAgentEnvelope(message)) {
      setError(message.error.message);
      return;
    }
    try {
      const rendererDataModel = processor.getRendererDataModel('1.0');
      const inbound = await postRendererToAgent(
        message,
        rendererDataModel ? { a2uiRendererDataModel: rendererDataModel } : undefined,
      );
      const actionResult = extractActionResult(inbound);
      if (actionResult?.nextStep !== 'compose' && inbound.length > 0) {
        applyMessages(inbound, false);
      }

      const row = ledgerFromAction(actionResult);
      if (row) {
        setLedger((current) => mergeLedger(current, row));
      }
      void refreshLedger();

      if (actionResult?.nextStep === 'compose') {
        const recordId = actionResult.recordId ?? selectedIdRef.current;
        const record = demoInfoRef.current?.records.find((item) => item.id === recordId);
        if (record) {
          setSlotCaption(record.caption);
          setCurrentStep('compose');
          void composeRecordRef.current(record);
        }
      } else if (actionResult?.nextStep === 'approval') {
        setSlotCaption('Layout was not generated.');
        setCurrentStep('approval');
        setRunStatus('Host persisted the draft and returned the approval surface.');
      } else if (
        actionResult?.nextStep === 'outcome'
        || actionResult?.status === 'approved'
        || actionResult?.status === 'rejected'
      ) {
        setSlotCaption('Layout was not generated.');
        setCurrentStep('outcome');
        setRunStatus(
          actionResult.status === 'approved'
            ? `Change ${actionResult.changeId ?? ''} approved in the host ledger.`
            : `Change ${actionResult.changeId ?? ''} rejected — write was not applied.`,
        );
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Action failed');
    }
  };

  useEffect(() => {
    void fetchDemoInfo()
      .then((info) => {
        setDemoInfo(info);
        demoInfoRef.current = info;
        setLedger(info.ledger ?? []);
      })
      .catch((err: unknown) => {
        setDemoInfoError(err instanceof Error ? err.message : 'Failed to load demo info');
      });
  }, []);

  useEffect(() => {
    const createdSub = processor.onSurfaceCreated(syncSurfaces);
    const deletedSub = processor.onSurfaceDeleted(syncSurfaces);
    return () => {
      createdSub.unsubscribe();
      deletedSub.unsubscribe();
    };
  }, [processor, syncSurfaces]);

  const clearSurfaces = useCallback(() => {
    applyMessages([], true);
    setError(null);
    setRunStatus(null);
    setToolProgress(null);
    setSelectedId(null);
    setSlotCaption(null);
    setCurrentStep(null);
  }, [applyMessages]);

  const handleUtilizationEvent = useCallback((event: StreamUtilizationEvent) => {
    switch (event.type) {
      case 'runStarted':
        setRunStatus('Composing slot for this case…');
        break;
      case 'runFinished':
        setRunStatus('Slot ready.');
        setToolProgress(null);
        break;
      case 'runError':
        setRunStatus('Run failed');
        break;
      case 'toolProgress': {
        if (event.data !== null && typeof event.data === 'object') {
          const toolName = 'toolName' in event.data && typeof event.data.toolName === 'string'
            ? event.data.toolName
            : undefined;
          const phase = 'phase' in event.data && typeof event.data.phase === 'string'
            ? event.data.phase
            : undefined;
          if (toolName) {
            const phaseLabel = phase === 'end' ? 'finished' : 'running';
            setToolProgress(`${toolName} ${phaseLabel}`);
          }
        }
        break;
      }
      default:
        break;
    }
  }, []);

  const composeRecord = useCallback(async (record: DemoRecord) => {
    const content = record.content;
    if (!content) {
      setError('Composed record is missing case content.');
      return;
    }
    setLoading(true);
    setError(null);
    applyMessages([], true);

    let streamFailed = false;
    try {
      await streamSurface(
        content,
        (message) => {
          try {
            processor.processMessages([message]);
            syncSurfaces();
          } catch (processingError) {
            const detail = processingError instanceof Error
              ? processingError.message
              : String(processingError);
            streamFailed = true;
            setError(`Invalid A2UI message from server: ${detail}`);
          }
        },
        (err) => {
          streamFailed = true;
          setError(err);
        },
        handleUtilizationEvent,
        {
          intent: 'case_slot',
          instructions: record.instructions,
        },
        processor,
      );

      if (!streamFailed && record.dataModelSeeds) {
        processor.processMessages(applyDataModelSeeds(record.dataModelSeeds));
        syncSurfaces();
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unknown error');
    } finally {
      setLoading(false);
    }
  }, [processor, applyMessages, handleUtilizationEvent, syncSurfaces]);
  composeRecordRef.current = composeRecord;

  const openRecord = useCallback(async (record: DemoRecord) => {
    if (loading) return;
    setSelectedId(record.id);
    selectedIdRef.current = record.id;
    setSlotCaption(null);
    setError(null);
    setToolProgress(null);
    setRunStatus(null);
    setCurrentStep('brief');
    applyMessages([], true);
    setLoading(true);

    try {
      const surface = await fetchDemoSurface(record.id);
      applyMessages(surface.messages, true);
      setSlotCaption(surface.caption);
      setCurrentStep(surface.step);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to open record');
    } finally {
      setLoading(false);
    }
  }, [loading, applyMessages]);

  const records = demoInfo?.records ?? [];
  const currentStepIndex = demoInfo?.steps?.findIndex((item) => item.id === currentStep) ?? -1;

  return (
    <div className="app">
      <header className="app-header">
        <div className="app-header-copy">
          <h1>{demoInfo?.productName ?? 'payments-api workspace'}</h1>
          <h2 className="story-title">{demoInfo?.storyTitle ?? 'Your page, one slot'}</h2>
          <p>
            {demoInfo?.storyBlurb
              ?? 'This workspace is the product you own. The slot is the only region that speaks A2UI.'}
          </p>
          {demoInfoError && (
            <p className="demo-info-warning">
              Demo metadata unavailable ({demoInfoError}). Start the showcase host on port 5001.
            </p>
          )}
        </div>
        {demoInfo?.steps && demoInfo.steps.length > 0 && (
          <ol className="step-rail" aria-label="Runtime walkthrough">
            {demoInfo.steps.map((step, index) => {
              const onApprovalSurface = currentStep === 'approval' && step.id === 'write';
              const stateClass = currentStep == null
                ? ''
                : index < currentStepIndex && !onApprovalSurface
                  ? ' is-done'
                  : step.id === currentStep || onApprovalSurface
                    ? ' is-current'
                    : '';
              return (
                <li key={step.id} className={`step-rail-item${stateClass}`}>
                  <span className="step-rail-index">{index + 1}</span>
                  <span className="step-rail-copy">
                    <span className="step-rail-label">{step.label}</span>
                    <span className="step-rail-kind">{step.kind}</span>
                  </span>
                </li>
              );
            })}
          </ol>
        )}
      </header>

      <div className="workspace">
        <aside className="record-panel">
          <h3>Records</h3>
          <ul className="record-list">
            {records.map((record) => (
              <li key={record.id}>
                <button
                  type="button"
                  className={`record-row${selectedId === record.id ? ' is-selected' : ''}`}
                  onClick={() => void openRecord(record)}
                  disabled={loading || !demoInfo}
                  aria-current={selectedId === record.id ? 'true' : undefined}
                >
                  <span className="record-id">{record.id}</span>
                  <span className="record-title">{record.title}</span>
                  <span className="record-flags">{record.flags.join(' · ')}</span>
                  <span className="record-kind">{record.surfaceKind}</span>
                </button>
              </li>
            ))}
          </ul>
          <button type="button" className="secondary-button reset-button" onClick={clearSurfaces} disabled={loading}>
            Reset
          </button>
        </aside>

        <section className="slot" aria-label={demoInfo?.slotLabel ?? 'GenUI slot'}>
          <div className="slot-header">
            <span className="slot-label">{demoInfo?.slotLabel ?? 'GenUI slot'}</span>
            {slotCaption && <span className="slot-caption">{slotCaption}</span>}
          </div>

          {error && (
            <div className="a2ui-error">
              <h3>Error</h3>
              <p>{error}</p>
            </div>
          )}

          {(runStatus || toolProgress) && (
            <div className="a2ui-run-status">
              {runStatus && !isRawPayload(runStatus) && <p>{runStatus}</p>}
              {toolProgress && <p className="a2ui-tool-progress">{toolProgress}</p>}
            </div>
          )}

          <div className="surface-container">
            {surfaces.length === 0 ? (
              <div className="a2ui-empty">
                <p>
                  {loading
                    ? (currentStep === 'compose'
                      ? 'Composing slot for this case…'
                      : 'Filling slot…')
                    : 'Select a record. This slot is the only region that speaks A2UI.'}
                </p>
              </div>
            ) : (
              <MarkdownContext.Provider value={renderMarkdown}>
                {surfaces.map((surface) => (
                  <A2uiSurface key={surface.id} surface={surface} />
                ))}
              </MarkdownContext.Provider>
            )}
          </div>
        </section>
      </div>

      <section className="ledger" aria-label="Host ledger">
        <h3>Ledger</h3>
        {ledger.length === 0 ? (
          <p className="ledger-empty">No writes yet. Submitting from the slot persists here — in this Spring host.</p>
        ) : (
          <table>
            <thead>
              <tr>
                <th>Id</th>
                <th>Status</th>
                <th>Service</th>
                <th>Type</th>
              </tr>
            </thead>
            <tbody>
              {ledger.map((row) => (
                <tr key={row.id}>
                  <td><code>{row.id}</code></td>
                  <td>{row.status}</td>
                  <td>{row.service ?? '—'}</td>
                  <td>{row.changeType ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
