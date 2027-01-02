// Strictly in-memory UI Preview Sandbox dataset (never written to Firebase).
const NOW = Date.now();
const MIN = 60 * 1000;
const HR = 3600 * 1000;

export function buildPreviewData() {
    return {
        hotels: {
            gh_69587157: {
                business_details: {
                    hotelName: 'Ganga Homes Heritage',
                    city: 'Varanasi',
                    address: 'Dashashwamedh Ghat Road, Varanasi',
                    contact: '+91 98765 43210',
                    email: 'owner@gangahomes.in',
                    isPropertyOpen: true,
                    cmsStatus: 'LIVE'
                },
                rooms: { r1: { roomType: 'Deluxe AC' }, r2: { roomType: 'Family Suite' }, r3: { roomType: 'Ghat View' } },
                bookings: {
                    bk_1: { bookingNumber: '9823410021', guestName: 'Aarav Sharma', guestPhone: '9811100021', roomType: 'Deluxe AC', totalAmount: 5600, status: 'CONFIRMED', checkInDate: NOW + 6 * HR, checkOutDate: NOW + 54 * HR, timestamp: NOW - 2 * HR },
                    bk_2: { bookingNumber: '9823410088', guestName: 'Meera Nair', guestPhone: '9822200088', roomType: 'Family Suite', totalAmount: 9200, status: 'CHECKED_IN', checkInDate: NOW - 12 * HR, checkOutDate: NOW + 36 * HR, timestamp: NOW - 28 * HR }
                },
                messages: {
                    msg_1: {
                        senderName: 'Aarav Sharma',
                        senderPhone: '9811100021',
                        bookingNumber: '9823410021',
                        text: 'Namaste, hum kal subah 9 baje Varanasi station pahunch rahe hain. Kya early check-in mil jayega?',
                        status: 'OPEN',
                        priority: 'HIGH',
                        assignedTeam: 'HOTEL_DESK',
                        assignedTo: 'Vikram Singh',
                        unread: true,
                        timestamp: NOW - 18 * MIN,
                        replies: {},
                        internalNotes: {
                            n1: { author: 'HQ Desk', text: 'Hotel owner se room availability confirm karni hai.', timestamp: NOW - 10 * MIN }
                        }
                    },
                    msg_2: {
                        senderName: 'Priya Verma',
                        senderPhone: '9844400112',
                        bookingNumber: '',
                        text: 'Mujhe 4 rooms chahiye 15 Jan se 17 Jan ke liye family wedding ke liye. Best discount rate bata sakte hain?',
                        status: 'IN_PROGRESS',
                        priority: 'NORMAL',
                        assignedTeam: 'CALL_CENTER',
                        assignedTo: 'Ananya Verma',
                        unread: true,
                        timestamp: NOW - 65 * MIN,
                        replies: {
                            r1: { sender: 'CMS', author: 'Ananya Verma', text: 'Hello Priya ji! We are checking group availability with Ganga Homes and will share a quote shortly.', timestamp: NOW - 45 * MIN }
                        },
                        internalNotes: {}
                    }
                }
            },
            kashi_river_view: {
                business_details: {
                    hotelName: 'Kashi River View Inn',
                    city: 'Varanasi',
                    address: 'Assi Ghat Lane, Varanasi',
                    contact: '+91 97654 11223',
                    email: 'desk@kashiriver.in',
                    isPropertyOpen: false,
                    cmsStatus: 'PAUSED',
                    cmsReason: 'Floor 2 AC maintenance until tomorrow morning'
                },
                rooms: { r1: { roomType: 'Standard AC' }, r2: { roomType: 'River Balcony' } },
                bookings: {
                    bk_3: { bookingNumber: '9823410104', guestName: 'Rohan Gupta', guestPhone: '9833300104', roomType: 'River Balcony', totalAmount: 4800, status: 'CONFIRMED', checkInDate: NOW + 24 * HR, checkOutDate: NOW + 48 * HR, timestamp: NOW - 5 * HR }
                },
                messages: {
                    msg_3: {
                        senderName: 'Rohan Gupta',
                        senderPhone: '9833300104',
                        bookingNumber: '9823410104',
                        text: 'Website par hotel closed dikha raha hai — kya meri kal ki booking confirmed hai?',
                        status: 'OPEN',
                        priority: 'URGENT',
                        assignedTeam: 'CALL_CENTER',
                        assignedTo: '',
                        unread: true,
                        timestamp: NOW - 7 * MIN,
                        replies: {},
                        internalNotes: {}
                    }
                }
            },
            ayodhya_saryu: {
                business_details: {
                    hotelName: 'Saryu Residency & Suites',
                    city: 'Ayodhya',
                    address: 'Ram Path, Ayodhya',
                    contact: '+91 99111 77889',
                    email: 'admin@saryuresidency.in',
                    isPropertyOpen: false,
                    cmsStatus: 'SUSPENDED',
                    cmsReason: 'Duplicate room pricing complaint — awaiting admin confirmation'
                },
                rooms: { r1: { roomType: 'Executive Room' } },
                bookings: {},
                messages: {}
            }
        },
        admins: {
            adm_1: { name: 'Ramesh Tiwari', email: 'owner@gangahomes.in', phone: '9876543210', hotelId: 'gh_69587157', role: 'ADMIN' },
            adm_2: { name: 'Suresh Mishra', email: 'desk@kashiriver.in', phone: '9765411223', hotelId: 'kashi_river_view', role: 'ADMIN' },
            adm_3: { name: 'Deepak Verma', email: 'admin@saryuresidency.in', phone: '9911177889', hotelId: 'ayodhya_saryu', role: 'ADMIN' }
        },
        cms: {
            teams: {
                CALL_CENTER: { id: 'CALL_CENTER', name: 'Call Center & Support', color: '#2563EB' },
                HOTEL_DESK: { id: 'HOTEL_DESK', name: 'Hotel Coordination', color: '#0D9488' },
                FINANCE: { id: 'FINANCE', name: 'Finance & Billing', color: '#16A34A' },
                IT_TECH: { id: 'IT_TECH', name: 'IT / Technical', color: '#7C3AED' },
                MARKETING: { id: 'MARKETING', name: 'Marketing & Growth', color: '#D97706' },
                OPERATIONS: { id: 'OPERATIONS', name: 'Operations & Management', color: '#1E3A8A' }
            },
            staff: {
                u_hq: { uid: 'u_hq', userId: 'hq-admin', name: 'Founder HQ', email: 'hq-admin@cms.staydesk.in', teams: { OPERATIONS: true }, role: 'SUPER_ADMIN', status: 'ACTIVE' },
                u_cc: { uid: 'u_cc', userId: 'cc-ananya', name: 'Ananya Verma', email: 'cc-ananya@cms.staydesk.in', teams: { CALL_CENTER: true }, role: 'STAFF', status: 'ACTIVE' },
                u_hd: { uid: 'u_hd', userId: 'hd-vikram', name: 'Vikram Singh', email: 'hd-vikram@cms.staydesk.in', teams: { HOTEL_DESK: true }, role: 'STAFF', status: 'ACTIVE' },
                u_it: { uid: 'u_it', userId: 'it-karan', name: 'Karan Mehta', email: 'it-karan@cms.staydesk.in', teams: { IT_TECH: true }, role: 'STAFF', status: 'ACTIVE' }
            },
            tickets: {
                tk_1: { id: 'tk_1', hotelId: 'kashi_river_view', category: 'Account / Status', subject: 'Request to reopen property after AC repair', description: 'Maintenance finishes tomorrow at 9 AM. Please resume bookings.', priority: 'HIGH', status: 'OPEN', assignedTeam: 'OPERATIONS', createdBy: 'Suresh Mishra', createdAt: NOW - 2 * HR, dueAt: NOW + 4 * HR, replies: {} },
                tk_2: { id: 'tk_2', hotelId: 'gh_69587157', category: 'OTA / Calendar Sync', subject: 'Booking.com iCal delayed by 1 hour', description: 'Please check sync feed refresh status.', priority: 'NORMAL', status: 'IN_PROGRESS', assignedTeam: 'IT_TECH', createdBy: 'Ramesh Tiwari', createdAt: NOW - 9 * HR, dueAt: NOW + 15 * HR, replies: { r1: { author: 'Karan Mehta', text: 'Checking feed response time now.', timestamp: NOW - 7 * HR } } },
                tk_3: { id: 'tk_3', hotelId: 'ayodhya_saryu', category: 'Payment / Billing', subject: 'Explanation needed for hotel suspension', description: 'We corrected the deluxe room tariff and uploaded proof.', priority: 'URGENT', status: 'OPEN', assignedTeam: 'FINANCE', createdBy: 'Deepak Verma', createdAt: NOW - 3 * HR, dueAt: NOW - 30 * MIN, replies: {} }
            },
            templates: {
                tp_1: { id: 'tp_1', title: 'Early Check-in', text: 'Namaste! We are checking early check-in availability with the hotel front desk and will confirm shortly.' },
                tp_2: { id: 'tp_2', title: 'Booking Confirmed', text: 'Your reservation is 100% confirmed. Please carry a valid government photo ID at check-in.' },
                tp_3: { id: 'tp_3', title: 'Hotel Maintenance Note', text: 'The property is temporarily paused for maintenance, but existing confirmed bookings remain safe. Our team is coordinating with the hotel.' },
                tp_4: { id: 'tp_4', title: 'Escalated to Team', text: 'Thank you for reaching out. Your query has been assigned to our specialist team for priority resolution.' }
            },
            audit_logs: {
                al_1: { id: 'al_1', actor: 'hq-admin', action: 'HOTEL_PAUSED', target: 'kashi_river_view', reason: 'Floor 2 AC maintenance until tomorrow morning', before: { isPropertyOpen: true, cmsStatus: 'LIVE' }, after: { isPropertyOpen: false, cmsStatus: 'PAUSED' }, timestamp: NOW - 4 * HR },
                al_2: { id: 'al_2', actor: 'hq-admin', action: 'HOTEL_SUSPENDED', target: 'ayodhya_saryu', reason: 'Duplicate room pricing complaint', before: { isPropertyOpen: true, cmsStatus: 'LIVE' }, after: { isPropertyOpen: false, cmsStatus: 'SUSPENDED' }, timestamp: NOW - 11 * HR },
                al_3: { id: 'al_3', actor: 'cc-ananya', action: 'MSG_ASSIGNED', target: 'gh_69587157/msg_1', reason: 'Needs front-desk check-in approval', before: { assignedTeam: '' }, after: { assignedTeam: 'HOTEL_DESK' }, timestamp: NOW - 15 * MIN }
            }
        }
    };
}
