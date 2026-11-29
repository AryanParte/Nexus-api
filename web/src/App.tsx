import { useEffect, useState } from "react";
import Overview from "./Overview";
import { Registry, ApiDetail } from "./Registry";
import { Compare, AnalysisView } from "./Compare";
import { Consumers, VerificationView } from "./Consumers";
import { Releases, DecisionView, AttemptView } from "./Releases";
const tabs = [
  ["overview", "Overview", "◉"],
  ["registry", "API registry", "▤"],
  ["compare", "Compatibility", "⇄"],
  ["consumers", "Consumers", "◎"],
  ["releases", "Releases", "◇"],
];
export default function App() {
  const [route, setRoute] = useState(
    () => location.hash.slice(1) || "overview",
  );
  useEffect(() => {
    const change = () => {
      setRoute(location.hash.slice(1) || "overview");
      window.scrollTo(0, 0);
    };
    window.addEventListener("hashchange", change);
    return () => window.removeEventListener("hashchange", change);
  }, []);
  const [view, id] = route.split("/");
  const active =
    view === "api"
      ? "registry"
      : view === "analysis"
        ? "compare"
        : view === "verification"
          ? "consumers"
          : ["decision", "attempt"].includes(view)
            ? "releases"
            : view;
  let content;
  if (view === "overview") content = <Overview />;
  else if (view === "registry") content = <Registry />;
  else if (view === "api" && id) content = <ApiDetail id={id} />;
  else if (view === "compare") content = <Compare />;
  else if (view === "analysis" && id) content = <AnalysisView id={id} />;
  else if (view === "consumers") content = <Consumers />;
  else if (view === "verification" && id)
    content = <VerificationView id={id} />;
  else if (view === "releases") content = <Releases />;
  else if (view === "decision" && id) content = <DecisionView id={id} />;
  else if (view === "attempt" && id) content = <AttemptView id={id} />;
  else
    content = (
      <div className="panel form-panel">
        <h1>Page not found</h1>
        <a href="#registry">Open API registry</a>
      </div>
    );
  return (
    <div className="workspace">
      <a
        className="skip-link"
        href="#main"
        onClick={(e) => {
          e.preventDefault();
          document.getElementById("main")?.focus();
        }}
      >
        Skip to content
      </a>
      <aside className="sidebar">
        <a className="brand" href="#overview">
          <svg width="30" height="30" viewBox="0 0 32 32" aria-hidden="true">
            <path
              d="M5 25V7h6l10 18h6V7"
              fill="none"
              stroke="currentColor"
              strokeWidth="3"
            />
          </svg>
          Nexus
        </a>
        <p className="sidebar-caption">API lifecycle & compatibility</p>
        <nav aria-label="Workspace">
          {tabs.map(([key, label, icon]) => (
            <a
              key={key}
              href={"#" + key}
              aria-current={active === key ? "page" : undefined}
            >
              <span aria-hidden="true">{icon}</span>
              {label}
            </a>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <span className="environment-pill">Local workspace</span>
          <p>
            Built for careful
            <br />
            API evolution.
          </p>
        </div>
      </aside>
      <div className="workspace-body">
        <header className="workspace-bar">
          <span>Platform workspace</span>
          <span>Local development</span>
        </header>
        <main id="main" tabIndex={-1} key={route}>
          {content}
        </main>
      </div>
    </div>
  );
}
