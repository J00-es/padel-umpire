import {currentUser} from './social/api'
import {presentationMode} from './world'

// Keep personal data keyed by the active Beta tester. Guests use the device's existing profile.
export function playerKey(key:string){
 const uid=presentationMode()==='beta'&&currentUser()?.id
 return uid?'pp.beta.'+uid+'.'+key.slice(3):key
}
