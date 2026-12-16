import React, { useState } from 'react';

/**
 * 9:16 Vertical Dark-Mode Daily Visual Route Audit Report
 * Matches exact corporate branding: PHEONIX POLY PRODUCTS PVT. LTD.
 */
export default function RouteAuditReport({ report }) {
  const [selectedPhoto, setSelectedPhoto] = useState(null);
  if (!report) return null;

  const { executive, date, vehicle, shift, visits, hasEndOdometer, endOdoLabel } = report;
  const totalOdoKm = shift && shift.odometer_distance_km !== null ? `${shift.odometer_distance_km} KM` : 'N/A';

  return (
    <div className="flex flex-col lg:flex-row gap-6 items-start">
      {/* 9:16 Vertical Report Canvas */}
      <div
        id="route-audit-canvas"
        className="w-[450px] min-h-[800px] bg-[#0B0F17] text-white border border-slate-800 rounded-xl overflow-hidden shadow-2xl flex flex-col justify-between font-sans"
      >
        {/* Top Header */}
        <div className="p-4 bg-[#111827] border-b border-amber-500/30 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <img src="/pheonix-logo.png" alt="Pheonix Logo" className="w-11 h-11 rounded-full object-cover border border-amber-400" />
            <div>
              <h2 className="text-amber-400 font-extrabold text-sm tracking-wide leading-tight">
                PHEONIX POLY PRODUCTS PVT. LTD.
              </h2>
              <p className="text-[10px] text-slate-400 uppercase tracking-widest">Field Force Audit System</p>
            </div>
          </div>
          <span className="px-2 py-1 text-[9px] font-bold bg-amber-500/10 text-amber-300 border border-amber-500/40 rounded">
            OFFICIAL AUDIT REPORT • ROUTE MAP
          </span>
        </div>

        {/* Main Title & Subtitle */}
        <div className="px-4 py-3 bg-[#0F172A] border-b border-slate-800">
          <h1 className="text-sm font-bold text-white tracking-wide">
            FIELD ROUTE AUDIT | SALES EXECUTIVE: <span className="text-amber-400">{executive.name.toUpperCase()}</span>
          </h1>
          <p className="text-xs text-slate-400 mt-0.5">
            {visits[0]?.district || 'Karnataka'} District, Karnataka, India • Date: {date} • Vehicle: {vehicle}
          </p>
        </div>

        {/* Dark Charcoal Map + Chronological Stop Callouts */}
        <div className="relative flex-1 bg-[#141923] p-4 space-y-2.5 overflow-y-auto">
          <div className="flex justify-between items-center text-[10px] text-slate-400 border-b border-slate-800 pb-1.5">
            <span>CHRONOLOGICAL GPS ROUTE (CYAN → AMBER)</span>
            <span className="font-mono text-cyan-400">N ↑ | SCALE: GPS VERIFIED</span>
          </div>

          {/* Green START Pin */}
          {shift && (
            <div className="flex items-start gap-3 p-2.5 rounded-lg bg-emerald-950/40 border border-emerald-500/40">
              <span className="px-2 py-0.5 text-[10px] font-bold bg-emerald-500 text-black rounded">START</span>
              <div className="text-xs flex-1">
                <div className="font-semibold text-emerald-300">Shift Started • {shift.start_time}</div>
                <div className="text-slate-300">Start Odometer: <span className="font-mono text-amber-300">{shift.start_odometer} km</span></div>
              </div>
              {shift.start_odo_photo_url && (
                <button
                  onClick={() => setSelectedPhoto({ title: 'Starting Odometer', url: shift.start_odo_photo_url, time: shift.start_time, gps: `${shift.start_lat}, ${shift.start_lng}` })}
                  className="text-[11px] text-cyan-400 underline"
                >
                  Odo Photo
                </button>
              )}
            </div>
          )}

          {/* Yellow/Gold Numbered Shop Pins */}
          {visits.map((v, index) => {
            const isLastWithoutEndOdo = !hasEndOdometer && index === visits.length - 1;
            return (
              <div
                key={v.id}
                onClick={() => setSelectedPhoto({ title: v.shop_name_snapshot, url: v.photo_url, time: v.arrival_time, gps: `${v.latitude}, ${v.longitude}`, area: `${v.area_village}, ${v.taluk}, ${v.district}` })}
                className={`cursor-pointer flex items-start gap-3 p-2.5 rounded-lg border transition ${
                  isLastWithoutEndOdo
                    ? 'bg-red-950/40 border-red-500/50'
                    : 'bg-slate-900/90 border-amber-500/30 hover:border-amber-400'
                }`}
              >
                <span className={`px-2 py-0.5 text-[10px] font-extrabold rounded ${
                  isLastWithoutEndOdo ? 'bg-red-500 text-white' : 'bg-amber-400 text-black'
                }`}>
                  {isLastWithoutEndOdo ? `END #${v.stopNumber}` : `#${v.stopNumber}`}
                </span>
                <div className="text-xs flex-1">
                  <div className="font-bold text-white">{v.shop_name_snapshot}</div>
                  <div className="text-slate-400 text-[11px]">
                    Time: {v.arrival_time} • Area: {v.area_village !== 'Unavailable' ? v.area_village : v.district}
                  </div>
                  {isLastWithoutEndOdo && (
                    <div className="text-red-400 font-semibold text-[11px] mt-0.5">No End ODO — Calculated up to last visit</div>
                  )}
                  {v.flags?.length > 0 && (
                    <div className="text-rose-400 text-[10px] font-semibold mt-0.5">⚠ Flag: {v.flags.join(', ')}</div>
                  )}
                </div>
                <span className="text-[10px] text-cyan-400 underline">Photo</span>
              </div>
            );
          })}

          {/* Red END Pin (when ending odometer is present) */}
          {shift && hasEndOdometer && (
            <div className="flex items-start gap-3 p-2.5 rounded-lg bg-red-950/40 border border-red-500/50">
              <span className="px-2 py-0.5 text-[10px] font-bold bg-red-500 text-white rounded">END</span>
              <div className="text-xs flex-1">
                <div className="font-semibold text-red-300">Shift Ended • {shift.end_time}</div>
                <div className="text-slate-300">End Odometer: <span className="font-mono text-amber-300">{shift.end_odometer} km</span></div>
              </div>
            </div>
          )}
        </div>

        {/* Bottom Summary Card */}
        <div className="p-4 bg-[#111827] border-t border-amber-500/40">
          <div className="flex justify-between items-end mb-3">
            <div>
              <div className="text-[10px] text-slate-400 uppercase">Total Distance (Odometer)</div>
              <div className="text-2xl font-black text-amber-400">{totalOdoKm}</div>
            </div>
            <div className="text-right text-xs text-slate-300">
              <div>Start ODO: <span className="font-mono text-white">{shift ? `${shift.start_odometer} km` : 'N/A'}</span></div>
              <div>End ODO: <span className="font-mono text-white">{endOdoLabel}</span></div>
            </div>
          </div>
          <div className="grid grid-cols-3 gap-2 pt-2 border-t border-slate-800 text-[11px]">
            <div>
              <span className="text-slate-400 block">Shop Visits</span>
              <span className="font-bold text-white">{visits.length} Shops</span>
            </div>
            <div>
              <span className="text-slate-400 block">Vehicle</span>
              <span className="font-bold text-white">{vehicle}</span>
            </div>
            <div>
              <span className="text-slate-400 block">GPS Road Est.</span>
              <span className="font-bold text-cyan-400">{shift?.gps_road_distance_km ? `${shift.gps_road_distance_km} km` : 'Route Verified'}</span>
            </div>
          </div>
        </div>
      </div>

      {/* Interactive Photo Evidence Viewer */}
      {selectedPhoto && (
        <div className="w-full max-w-md bg-slate-900 border border-slate-700 rounded-xl p-4 text-white">
          <div className="flex justify-between items-center mb-2">
            <h3 className="font-bold text-amber-400">{selectedPhoto.title}</h3>
            <button onClick={() => setSelectedPhoto(null)} className="text-xs text-slate-400 hover:text-white">Close ✕</button>
          </div>
          <p className="text-xs text-slate-300 mb-1">Captured: {selectedPhoto.time}</p>
          <p className="text-xs text-cyan-400 font-mono mb-3">GPS: {selectedPhoto.gps}</p>
          {selectedPhoto.url ? (
            <img src={selectedPhoto.url} alt={selectedPhoto.title} className="w-full rounded-lg border border-slate-700" />
          ) : (
            <div className="p-8 text-center text-xs text-slate-400 bg-slate-950 rounded-lg">Original photo stored in Google Drive</div>
          )}
        </div>
      )}
    </div>
  );
}
