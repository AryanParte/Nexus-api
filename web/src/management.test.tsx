import { act, render, screen, fireEvent } from "@testing-library/react";
import { describe, it, expect, vi } from "vitest";
import { request, collection, ApiError } from "./management";
import { useState } from "react";
import { useRemote, Badge, Notice, Field, DocumentInput } from "./ui";
const response = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
describe("management request boundaries", () => {
  it("sends explicit mutation headers without runner credentials", async () => {
    const mock = vi.fn().mockResolvedValue(response({ id: "created" }));
    vi.stubGlobal("fetch", mock);
    await request("/apis", { method: "POST", body: { name: "orders" } });
    expect(mock).toHaveBeenCalledWith(
      "/api/v1/apis",
      expect.objectContaining({
        method: "POST",
        body: '{"name":"orders"}',
        headers: {
          Accept: "application/json",
          "Content-Type": "application/json",
          "X-Nexus-Request": "1",
        },
      }),
    );
  });
  it("rejects an oversized encoded body before transmission", async () => {
    const mock = vi.fn();
    vi.stubGlobal("fetch", mock);
    await expect(
      request("/apis", {
        method: "POST",
        body: { description: "界".repeat(400000) },
      }),
    ).rejects.toMatchObject({ code: "PAYLOAD_TOO_LARGE" });
    expect(mock).not.toHaveBeenCalled();
  });
  it("preserves stale revision conflicts and recovery guidance", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          response(
            {
              detail: "Resource changed.",
              code: "STALE_REVISION",
              requestId: "conflict-1",
            },
            409,
          ),
        ),
    );
    let error: Error | undefined;
    try {
      await request("/apis/a", { method: "PATCH", body: {} });
    } catch (e) {
      error = e as Error;
    }
    expect(error).toBeInstanceOf(ApiError);
    render(<Notice error={error} />);
    expect(screen.getByRole("alert")).toHaveTextContent("STALE_REVISION");
    expect(screen.getByRole("alert")).toHaveTextContent("conflict-1");
    expect(screen.getByRole("alert")).toHaveTextContent("Refresh");
  });
  it("reads all bounded pages instead of silently truncating a selector", async () => {
    const mock = vi
      .fn()
      .mockResolvedValueOnce(
        response(Array.from({ length: 100 }, (_, i) => ({ id: i }))),
      )
      .mockResolvedValueOnce(response([{ id: 100 }]));
    vi.stubGlobal("fetch", mock);
    const rows = await collection("/apis");
    expect(rows).toHaveLength(101);
    expect(mock.mock.calls[1][0]).toBe("/api/v1/apis?limit=100&offset=100");
  });
  it("does not apply an old response after the selected resource changes", async () => {
    const pending = new Map<string, (r: Response) => void>();
    vi.stubGlobal(
      "fetch",
      vi.fn(
        (path: string) =>
          new Promise<Response>((resolve) => pending.set(path, resolve)),
      ),
    );
    function Probe({ path }: { path: string }) {
      const state = useRemote<{ name: string }>(path);
      return <p>{state.data?.name || "Loading"}</p>;
    }
    const view = render(<Probe path="/lines/old" />);
    view.rerender(<Probe path="/lines/new" />);
    await act(async () =>
      pending.get("/api/v1/lines/new")!(response({ name: "New line" })),
    );
    expect(screen.getByText("New line")).toBeInTheDocument();
    await act(async () =>
      pending.get("/api/v1/lines/old")!(response({ name: "Old line" })),
    );
    expect(screen.queryByText("Old line")).not.toBeInTheDocument();
    expect(screen.getByText("New line")).toBeInTheDocument();
  });
  it("keeps an unknown future state neutral", () => {
    render(<Badge value="FUTURE_STATE" />);
    expect(screen.getByText("FUTURE STATE")).toHaveClass("neutral");
  });
});

describe("accessible document forms", () => {
  it("keeps helper text out of the field name and exposes it as a description", () => {
    render(
      <Field label="API name" hint="Lowercase letters">
        <input />
      </Field>,
    );
    expect(
      screen.getByRole("textbox", { name: "API name" }),
    ).toHaveAccessibleDescription("Lowercase letters");
  });
  it("clears previous document contents when a newly selected file is oversized", async () => {
    function Editor() {
      const [value, setValue] = useState("previous document");
      return (
        <DocumentInput label="OpenAPI" value={value} onChange={setValue} />
      );
    }
    render(<Editor />);
    fireEvent.change(screen.getByLabelText("OpenAPI file", { exact: true }), {
      target: { files: [new File(["x".repeat(1048577)], "large.json")] },
    });
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "larger than 1 MiB",
    );
    expect(
      screen.getByLabelText("OpenAPI contents", { exact: true }),
    ).toHaveValue("");
  });
});
