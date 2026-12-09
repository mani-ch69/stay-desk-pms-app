export const ROOM_AMENITIES = Object.freeze([
    { id: 'wifi', label: 'Free Wi-Fi', icon: '📶' },
    { id: 'airConditioning', label: 'Air Conditioning', icon: '❄️' },
    { id: 'television', label: 'Television', icon: '📺' },
    { id: 'hotWater', label: 'Hot Water', icon: '🚿' },
    { id: 'privateBathroom', label: 'Private Bathroom', icon: '🛁' },
    { id: 'roomService', label: 'Room Service', icon: '🛎️' },
    { id: 'wardrobe', label: 'Wardrobe', icon: '👔' },
    { id: 'workDesk', label: 'Work Desk', icon: '🖥️' },
    { id: 'miniFridge', label: 'Mini Fridge', icon: '🧊' },
    { id: 'electricKettle', label: 'Electric Kettle', icon: '☕' },
    { id: 'dailyHousekeeping', label: 'Daily Housekeeping', icon: '🧹' },
    { id: 'balcony', label: 'Balcony', icon: '🌅' }
]);

export function normalizeRoomAmenities(value = {}) {
    const savedAmenities = value && typeof value === 'object' ? value : {};
    return Object.fromEntries(ROOM_AMENITIES.map(({ id }) => [id, savedAmenities[id] === true]));
}
