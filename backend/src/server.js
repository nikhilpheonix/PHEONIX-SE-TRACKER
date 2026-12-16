const express = require('express');
const cors = require('cors');
const multer = require('multer');
const XLSX = require('xlsx');
const Database = require('better-sqlite3');
const { google } = require('googleapis');
const jwt = require('jsonwebtoken');
const bcrypt = require('bcryptjs');
const fs = require('fs');
const path = require('path');
require('dotenv').config();

const app = express();
app.use(cors());
app.use(express.json({ limit: '25mb' }));

const upload = multer({ dest: 'uploads/' });
const db = new Database(path.join(__dirname, '../../database/pheonix_se_tracker_seed.db'));
const JWT_SECRET = process.env.JWT_SECRET || 'pheonix-se-tracker-change-in-prod';

// Google OAuth2 Client (configured for nikhilsharmasmt143@gmail.com initially, transferable to marketing@pheonixpoly.com)
const oauth2Client = new google.auth.OAuth2(
  process.env.GOOGLE_CLIENT_ID,
  process.env.GOOGLE_CLIENT_SECRET,
  process.env.GOOGLE_REDIRECT_URI || 'http://localhost:4000/api/auth/google/callback'
);

// --- AUTH & RBAC MIDDLEWARE ---
function authenticate(req, res, next) {
  const auth = req.headers.authorization;
  if (!auth || !auth.startsWith('Bearer ')) return res.status(401).json({ error: 'Unauthorized' });
  try {
    req.user = jwt.verify(auth.slice(7), JWT_SECRET);
    next();
  } catch (e) {
    return res.status(401).json({ error: 'Invalid token' });
  }
}

function requireManager(req, res, next) {
  if (!req.user || !['ADMIN', 'MANAGER'].includes(req.user.role)) {
    return res.status(403).json({ error: 'Manager or Admin access required' });
  }
  next();
}

// --- LOGIN ENDPOINT ---
app.post('/api/auth/login', (req, res) => {
  const { username, password } = req.body;
  // Manager / Boss login check
  if (username === 'nikhil' || username === 'nikhilsharmasmt143@gmail.com') {
    const token = jwt.sign({ id: 0, name: 'Nikhil Sharma', role: 'ADMIN' }, JWT_SECRET, { expiresIn: '7d' });
    return res.json({ token, user: { id: 0, name: 'Nikhil Sharma', role: 'ADMIN' } });
  }
  if (username === 'shravan' || username === 'boss') {
    const token = jwt.sign({ id: -1, name: 'Shravan Sir', role: 'MANAGER' }, JWT_SECRET, { expiresIn: '7d' });
    return res.json({ token, user: { id: -1, name: 'Shravan Sir', role: 'MANAGER' } });
  }
  // Executive login
  const exec = db.prepare('SELECT * FROM executives WHERE LOWER(name) = LOWER(?) AND status = ?').get(username, 'ACTIVE');
  if (!exec) return res.status(401).json({ error: 'Executive not found or inactive' });
  const token = jwt.sign({ id: exec.id, name: exec.name, role: 'EXECUTIVE' }, JWT_SECRET, { expiresIn: '7d' });
  return res.json({ token, user: { id: exec.id, name: exec.name, role: 'EXECUTIVE', pjp_stage: exec.pjp_stage } });
});

// --- EXECUTIVE MANAGEMENT ---
app.get('/api/executives', authenticate, requireManager, (req, res) => {
  const rows = db.prepare(`
    SELECT e.*, COUNT(pa.id) AS assigned_shops
    FROM executives e
    LEFT JOIN pjp_assignments pa ON pa.executive_id = e.id AND pa.is_active = 1
    GROUP BY e.id
    ORDER BY e.name ASC
  `).all();
  res.json(rows);
});

app.post('/api/executives', authenticate, requireManager, (req, res) => {
  const { name, email, phone, pjp_stage } = req.body;
  const info = db.prepare('INSERT INTO executives (name, email, phone, pjp_stage) VALUES (?, ?, ?, ?)').run(
    name.trim(), email || null, phone || null, pjp_stage || 'MARKET_SCOUTING'
  );
  res.json({ id: info.lastInsertRowid, name, status: 'ACTIVE', pjp_stage: pjp_stage || 'MARKET_SCOUTING' });
});

app.patch('/api/executives/:id', authenticate, requireManager, (req, res) => {
  const { name, email, phone, status, pjp_stage } = req.body;
  db.prepare(`
    UPDATE executives SET
      name = COALESCE(?, name),
      email = COALESCE(?, email),
      phone = COALESCE(?, phone),
      status = COALESCE(?, status),
      pjp_stage = COALESCE(?, pjp_stage)
    WHERE id = ?
  `).run(name, email, phone, status, pjp_stage, req.params.id);
  res.json({ ok: true });
});

// --- EXECUTIVE ASSIGNED PJP (ISOLATED BY EXECUTIVE ID) ---
app.get('/api/my-pjp', authenticate, (req, res) => {
  const execId = req.user.role === 'EXECUTIVE' ? req.user.id : Number(req.query.executiveId);
  const visitDay = req.query.visitDay;
  let sql = `
    SELECT pa.*, s.dealer_code, s.company_name, s.district, s.taluk, s.gst_number, s.counter_type
    FROM pjp_assignments pa
    JOIN shops s ON s.id = pa.shop_id
    WHERE pa.executive_id = ? AND pa.is_active = 1 AND s.is_active = 1
  `;
  const params = [execId];
  if (visitDay) {
    sql += ' AND LOWER(pa.visit_day) = LOWER(?)';
    params.push(visitDay);
  }
  sql += ' ORDER BY s.district, s.taluk, s.company_name';
  res.json(db.prepare(sql).all(...params));
});

// --- EXCEL PJP UPLOAD, DIFF PREVIEW & VERSIONED IMPORT (SUPPORTS ALL OR SINGLE EXECUTIVE FOLDER UPLOAD) ---
app.post('/api/pjp/preview-import', authenticate, requireManager, upload.single('file'), (req, res) => {
  const targetExec = req.body.executiveName || 'ALL';
  const wb = XLSX.readFile(req.file.path);
  const sheet = wb.Sheets[wb.SheetNames[0]];
  const rows = XLSX.utils.sheet_to_json(sheet, { defval: null });

  const filtered = rows.filter(r => {
    const sp = (r['SALESPERSON'] || '').toString().trim();
    if (!sp || sp.toUpperCase() === 'TOTAL SALES') return false;
    if (targetExec !== 'ALL' && sp.toLowerCase() !== targetExec.toLowerCase()) return false;
    return true;
  });

  const existingShops = db.prepare('SELECT * FROM shops WHERE is_active = 1').all();
  const byDealerCode = new Map(existingShops.filter(s => s.dealer_code).map(s => [s.dealer_code.trim().toUpperCase(), s]));
  const byComposite = new Map(existingShops.map(s => [`${s.company_name.trim().toUpperCase()}|${(s.district||'').trim().toUpperCase()}`, s]));

  const preview = { newShops: [], modifiedShops: [], unchangedShops: [], missingDealerCodes: 0, totalRows: filtered.length, rows: filtered };
  const seenShopIds = new Set();

  for (const r of filtered) {
    const dc = r['DEALER CODE'] ? String(r['DEALER CODE']).trim().toUpperCase() : null;
    const cname = String(r['COMPANY NAME'] || '').trim();
    const dist = String(r['DISTRICT'] || '').trim();
    if (!dc) preview.missingDealerCodes++;

    const match = (dc && byDealerCode.get(dc)) || byComposite.get(`${cname.toUpperCase()}|${dist.toUpperCase()}`);
    if (!match) {
      preview.newShops.push({ dealerCode: dc || 'MISSING', companyName: cname, district: dist, taluk: r['TALUK'], visitDay: r['VISIT DAY'], salesperson: r['SALESPERSON'] });
    } else {
      seenShopIds.add(match.id);
      const changed = (match.taluk || '') !== (r['TALUK'] || '') || (match.gst_number || '') !== (r['GST NUMBER'] || '');
      if (changed) {
        preview.modifiedShops.push({ id: match.id, dealerCode: dc || 'MISSING', companyName: cname, district: dist });
      } else {
        preview.unchangedShops.push(match.id);
      }
    }
  }
  fs.unlinkSync(req.file.path);
  res.json(preview);
});

// --- OFFLINE SYNC ENDPOINT (IDEMPOTENT BY CLIENT UUID) ---
app.post('/api/sync/batch', authenticate, (req, res) => {
  const { shifts = [], visits = [], breadcrumbs = [] } = req.body;
  const execId = req.user.id;

  const insertShift = db.prepare(`
    INSERT INTO shifts (id, executive_id, shift_date, start_time, start_odometer, start_odo_photo_url, start_lat, start_lng, end_time, end_odometer, end_odo_photo_url, end_lat, end_lng, odometer_distance_km, status)
    VALUES (@id, @executive_id, @shift_date, @start_time, @start_odometer, @start_odo_photo_url, @start_lat, @start_lng, @end_time, @end_odometer, @end_odo_photo_url, @end_lat, @end_lng, @odometer_distance_km, @status)
    ON CONFLICT(id) DO UPDATE SET
      end_time=excluded.end_time,
      end_odometer=excluded.end_odometer,
      end_odo_photo_url=excluded.end_odo_photo_url,
      end_lat=excluded.end_lat,
      end_lng=excluded.end_lng,
      odometer_distance_km=excluded.odometer_distance_km,
      status=excluded.status
  `);

  const insertVisit = db.prepare(`
    INSERT OR IGNORE INTO shop_visits (
      id, shift_id, executive_id, shop_id, shop_name_snapshot, dealer_code_snapshot,
      arrival_time, departure_time, duration_minutes, latitude, longitude,
      pincode, area_village, taluk, district, memo_category, memo_notes, photo_url
    ) VALUES (
      @id, @shift_id, @executive_id, @shop_id, @shop_name_snapshot, @dealer_code_snapshot,
      @arrival_time, @departure_time, @duration_minutes, @latitude, @longitude,
      @pincode, @area_village, @taluk, @district, @memo_category, @memo_notes, @photo_url
    )
  `);

  const tx = db.transaction(() => {
    for (const s of shifts) {
      // Preserve decimal odometer exact precision
      const startOdo = Number(s.start_odometer);
      const endOdo = s.end_odometer !== null && s.end_odometer !== undefined ? Number(s.end_odometer) : null;
      const odoDist = endOdo !== null ? Number((endOdo - startOdo).toFixed(2)) : null;
      insertShift.run({ ...s, executive_id: execId, start_odometer: startOdo, end_odometer: endOdo, odometer_distance_km: odoDist });
    }
    for (const v of visits) {
      insertVisit.run({ ...v, executive_id: execId });
    }
  });
  tx();
  res.json({ syncedShifts: shifts.length, syncedVisits: visits.length });
});

// --- DAILY VISUAL ROUTE AUDIT REPORT ENGINE (9:16 REPORT DATA + ANOMALY FLAGS) ---
app.get('/api/reports/route-audit', authenticate, requireManager, (req, res) => {
  const { executiveId, date } = req.query;
  const exec = db.prepare('SELECT * FROM executives WHERE id = ?').get(executiveId);
  if (!exec) return res.status(404).json({ error: 'Executive not found' });

  const shift = db.prepare('SELECT * FROM shifts WHERE executive_id = ? AND shift_date = ?').get(executiveId, date);
  const visits = db.prepare('SELECT * FROM shop_visits WHERE executive_id = ? AND DATE(arrival_time) = ? ORDER BY arrival_time ASC').all(executiveId, date);

  // Flag duplicate GPS locations & missing GPS
  const seenCoords = new Set();
  const auditedVisits = visits.map((v, idx) => {
    const flags = [];
    if (!v.latitude || !v.longitude) flags.push('MISSING_GPS');
    const key = `${Number(v.latitude).toFixed(5)},${Number(v.longitude).toFixed(5)}`;
    if (seenCoords.has(key)) flags.push('DUPLICATE_GPS_LOCATION');
    seenCoords.add(key);
    return { ...v, stopNumber: idx + 1, flags };
  });

  res.json({
    companyName: 'PHEONIX POLY PRODUCTS PVT. LTD.',
    reportBadge: 'OFFICIAL AUDIT REPORT • ROUTE MAP',
    executive: exec,
    date,
    vehicle: 'Two-Wheeler',
    shift: shift || null,
    hasEndOdometer: Boolean(shift && shift.end_odometer !== null && shift.end_odometer !== undefined),
    endOdoLabel: shift && shift.end_odometer !== null ? `${shift.end_odometer} km` : 'No End ODO',
    visits: auditedVisits
  });
});

const PORT = process.env.PORT || 4000;
app.listen(PORT, () => console.log(`Pheonix SE Tracker API running on port ${PORT}`));
