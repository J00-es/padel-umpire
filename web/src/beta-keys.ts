import {currentUser} from './social/api'
import {presentationMode} from './world'

// Keep personal data keyed by the active Arcade player. Guests use the device's existing profile.
export function playerKey(key:string){
 const uid=presentationMode()==='arcade'&&currentUser()?.id
 return uid?'pp.beta.'+uid+'.'+key.slice(3):key
}
